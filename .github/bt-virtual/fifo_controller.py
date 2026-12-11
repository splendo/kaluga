"""Bumble software controller on a pair of FIFOs for bluetoothd's VirtualCTRL driver.

bluetoothd (BT_HCI_TRANSPORT=VIRT:VIRT:<prefix>) writes H4 host->controller packets to
<prefix>-in and reads controller->host packets from <prefix>-out. This process is the
other end. Optionally a second Bumble device on the same LocalLink acts as an LE
peripheral with a readable GATT characteristic, and each --peer transport gets a
controller of its own on that link, for a host such as the fixtures' Python peers.

usage: python fifo_controller.py <prefix> [--answers file.json] [--peripheral NAME] [--peer TRANSPORT ...]
"""

import argparse
import asyncio
import json
import logging
import os
import re
import stat
import time

from bumble import hci
from bumble.controller import Controller
from bumble.core import UUID, AdvertisingData, PhysicalTransport
from bumble.device import Device
from bumble.gatt import Characteristic, Service
from bumble.link import LocalLink
from bumble.transport import open_transport
from bumble.transport.common import StreamPacketSource

START = time.monotonic()
SERVICE = UUID("6E400001-B5A3-F393-E0A9-E50E24DCCA9E")
CHARACTERISTIC = UUID("6E400002-B5A3-F393-E0A9-E50E24DCCA9E")
VALUE = b"hello from bumble"

TYPES = {1: "CMD", 2: "ACL", 3: "SCO", 4: "EVT", 5: "ISO"}


def log(message):
    print(f"{time.monotonic() - START:9.3f} {message}", flush=True)


def describe(packet: bytes) -> str:
    kind = TYPES.get(packet[0], f"type{packet[0]}")
    try:
        parsed = hci.HCI_Packet.from_bytes(packet)
        text = re.sub(r"\x1b\[[0-9;]*m|\s+", " ", str(parsed))
    except Exception as error:  # an unparsable vendor packet is still worth logging
        text = f"unparsed ({error!r})"
    if packet[0] == 1:
        opcode = packet[1] | (packet[2] << 8)
        kind += f" 0x{opcode:04X} (ogf 0x{opcode >> 10:02X} ocf 0x{opcode & 0x3FF:03X})"
    if len(text) > 400:
        text = text[:400] + "..."
    return f"{kind} len={len(packet)} {packet[:24].hex()} {text}"


class FdSink:
    def __init__(self, fd):
        self.fd = fd

    def on_packet(self, packet: bytes):
        os.write(self.fd, packet)


class ToHost:
    """Controller -> daemon, logged."""

    def __init__(self, sink):
        self.sink = sink

    def on_packet(self, packet: bytes):
        log(f">>> {describe(packet)}")
        self.sink.on_packet(packet)


class ToController:
    """Daemon -> controller, logged; answers listed opcodes itself."""

    def __init__(self, controller: Controller, to_host: ToHost, answers: dict[int, bytes]):
        self.controller = controller
        self.to_host = to_host
        self.answers = answers

    def on_packet(self, packet: bytes):
        log(f"<<< {describe(packet)}")
        if packet[0] == 1:
            opcode = packet[1] | (packet[2] << 8)
            if opcode in self.answers:
                event = bytes([4, 0x0E, 4 + len(self.answers[opcode]), 1, packet[1], packet[2], 0]) + self.answers[opcode]
                log(f"    answered 0x{opcode:04X} from the answers table")
                self.to_host.on_packet(event)
                return
        self.controller.on_packet(packet)


class Link(LocalLink):
    """LocalLink that sends LE ACL from the connection's own address. Bumble uses the
    sender's random address, but bluetoothd connects with its public address while
    holding a random (private) one, so the peer would drop every packet."""

    def send_acl_data(self, sender_controller, destination_address, transport, data):
        connection = sender_controller.le_connections.get(destination_address)
        if transport == PhysicalTransport.LE and connection is not None:
            destination = self.find_le_controller(destination_address)
            if destination is not None:
                source = connection.self_address
                asyncio.get_running_loop().call_soon(
                    lambda: destination.on_link_acl_data(source, transport, data)
                )
            return
        super().send_acl_data(sender_controller, destination_address, transport, data)


class MacController(Controller):
    """Bumble's controller plus the two initiator behaviours bluetoothd relies on:
    connecting through the filter accept list (initiator_filter_policy 1, peer address
    all zeros) and reporting a cancelled connection attempt."""

    def __init__(self, *args, **kwargs):
        super().__init__(*args, **kwargs)
        self.accept_list: set[bytes] = set()

    def on_hci_le_add_device_to_filter_accept_list_command(self, command):
        self.accept_list.add(bytes(command.address))
        return super().on_hci_le_add_device_to_filter_accept_list_command(command)

    def on_hci_le_remove_device_from_filter_accept_list_command(self, command):
        self.accept_list.discard(bytes(command.address))
        return super().on_hci_le_remove_device_from_filter_accept_list_command(command)

    def on_hci_le_clear_filter_accept_list_command(self, command):
        self.accept_list.clear()
        return super().on_hci_le_clear_filter_accept_list_command(command)

    def on_advertising_pdu(self, pdu):
        pending = self.pending_le_connection
        if (
            pending is not None
            and pending.initiator_filter_policy == 1
            and bytes(pdu.advertiser_address) in self.accept_list
        ):
            log(f"    filter accept list match: connecting to {pdu.advertiser_address}")
            pending.peer_address_type = pdu.advertiser_address.address_type
            pending.peer_address = pdu.advertiser_address
        super().on_advertising_pdu(pdu)

    def on_hci_command(self, command):
        log(f"    UNSUPPORTED by Bumble: {command.name} 0x{command.op_code:04X}")
        if not isinstance(command, hci.HCI_SyncCommand):
            # Bumble stays silent on an unknown async command; the daemon would time out.
            self._send_hci_command_status(hci.HCI_ErrorCode.UNKNOWN_HCI_COMMAND_ERROR, command.op_code)
            return None
        return super().on_hci_command(command)

    def on_hci_read_remote_version_information_command(self, command):
        self._send_hci_command_status(hci.HCI_COMMAND_STATUS_PENDING, command.op_code)
        event = hci.HCI_Read_Remote_Version_Information_Complete_Event(
            status=hci.HCI_ErrorCode.SUCCESS,
            connection_handle=command.connection_handle,
            version=self.lmp_version,
            manufacturer_name=self.manufacturer_company_identifier,
            subversion=self.lmp_subversion,
        )
        asyncio.get_running_loop().call_soon(self.send_hci_packet, event)
        return None

    def create_le_connection(self, peer_address):
        super().create_le_connection(peer_address)
        self.report_link_ready(self.le_connections.get(peer_address))

    def on_le_connect_ind(self, packet):
        super().on_le_connect_ind(packet)
        connection = self.le_connections.get(packet.initiator_address)
        if connection is not None and connection.role == hci.Role.PERIPHERAL:
            self.report_link_ready(connection)

    def report_link_ready(self, connection):
        if connection is None:
            return
        # A real controller runs the PHY update and data length procedures on its own
        # after connecting, in either role; bluetoothd keeps the link not ready
        # (wait-for-phy, then LE_READY_WAIT_FOR_LENGTH) until it sees both events, and
        # until then leaves the peer's MTU exchange unanswered.
        loop = asyncio.get_running_loop()
        phy = hci.HCI_LE_PHY_Update_Complete_Event(
            status=hci.HCI_ErrorCode.SUCCESS,
            connection_handle=connection.handle,
            tx_phy=hci.Phy.LE_2M,
            rx_phy=hci.Phy.LE_2M,
        )
        length = hci.HCI_LE_Data_Length_Change_Event(
            connection_handle=connection.handle,
            max_tx_octets=self.suggested_max_tx_octets,
            max_tx_time=self.suggested_max_tx_time,
            max_rx_octets=self.suggested_max_tx_octets,
            max_rx_time=self.suggested_max_tx_time,
        )
        loop.call_later(0.05, self.send_hci_packet, phy)
        loop.call_later(0.06, self.send_hci_packet, length)

    def on_hci_le_create_connection_cancel_command(self, command):
        pending = self.pending_le_connection
        self.pending_le_connection = None
        result = super().on_hci_le_create_connection_cancel_command(command)
        if pending is not None:
            event = hci.HCI_LE_Connection_Complete_Event(
                status=hci.HCI_ErrorCode.UNKNOWN_CONNECTION_IDENTIFIER_ERROR,
                connection_handle=0,
                role=hci.Role.CENTRAL,
                peer_address_type=0,
                peer_address=hci.Address.ANY,
                connection_interval=0,
                peripheral_latency=0,
                supervision_timeout=0,
                central_clock_accuracy=0,
            )
            # after the Command Complete that the caller sends for this command
            asyncio.get_running_loop().call_soon(self.send_hci_packet, event)
        return result


def fifo(path):
    if not os.path.exists(path):
        os.mkfifo(path, 0o666)
    elif not stat.S_ISFIFO(os.stat(path).st_mode):
        raise SystemExit(f"{path} exists and is not a FIFO")
    os.chmod(path, 0o666)


async def start_peripheral(link: LocalLink, name: str):
    controller = Controller("peripheral", link=link, public_address="F0:F1:F2:F3:F4:02")
    device = Device.with_hci(name, hci.Address("F0:F1:F2:F3:F4:02"), controller, controller)
    device.add_service(
        Service(SERVICE, [Characteristic(CHARACTERISTIC, Characteristic.Properties.READ, Characteristic.READABLE, VALUE)])
    )
    device.advertising_data = bytes(
        AdvertisingData(
            [
                (AdvertisingData.FLAGS, bytes([0x06])),
                (AdvertisingData.COMPLETE_LOCAL_NAME, name.encode()),
            ]
        )
    )
    device.on("connection", lambda c: log(f"peripheral: connection from {c.peer_address}"))
    device.on("disconnection", lambda r: log(f"peripheral: disconnection reason={r}"))
    await device.power_on()
    await device.start_advertising(auto_restart=True)
    log(f"peripheral {name} advertising, service {SERVICE}, characteristic {CHARACTERISTIC} = {VALUE!r}")
    return device


async def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("prefix")
    parser.add_argument("--answers")
    parser.add_argument("--peripheral")
    parser.add_argument("--address", default="F0:F1:F2:F3:F4:01")
    parser.add_argument("--peer", action="append", default=[], metavar="TRANSPORT")
    parser.add_argument("--debug", action="store_true")
    args = parser.parse_args()
    logging.basicConfig(level=logging.DEBUG if args.debug else logging.WARNING)

    answers = {}
    if args.answers:
        for key, value in json.load(open(args.answers))["answers"].items():
            answers[int(key, 16)] = bytes.fromhex(value)

    path_in, path_out = f"{args.prefix}-in", f"{args.prefix}-out"
    fifo(path_in)
    fifo(path_out)
    # O_RDWR on both FIFOs: neither open blocks, a daemon restart never gives us EOF,
    # and the daemon's own blocking O_WRONLY open of -in finds a reader at once.
    fd_in = os.open(path_in, os.O_RDWR | os.O_NONBLOCK)
    fd_out = os.open(path_out, os.O_RDWR | os.O_NONBLOCK)
    loop = asyncio.get_running_loop()
    _, source = await loop.connect_read_pipe(StreamPacketSource, os.fdopen(fd_in, "rb", buffering=0))
    # Not an asyncio write pipe: on an O_RDWR FIFO it sees our own written bytes as
    # readable, takes that for the peer closing, and closes the fd.
    os.set_blocking(fd_out, True)

    link = Link()
    to_host = ToHost(FdSink(fd_out))
    controller = MacController("macos", link=link, public_address=args.address)
    # bluetoothd checks the supported-commands mask before sending a command, and
    # Bumble's default mask leaves out commands it does handle.
    controller.supported_commands = set(controller.supported_commands)
    for opcode in hci.HCI_SUPPORTED_COMMANDS_MASKS:
        if hasattr(controller, f"on_{hci.HCI_Command.command_name(opcode).lower()}") or opcode in answers:
            controller.supported_commands.add(opcode)
    controller.host = to_host
    source.set_packet_sink(ToController(controller, to_host, answers))
    log(f"controller {args.address} on {path_in} (reads) / {path_out} (writes)")

    if args.peripheral:
        await start_peripheral(link, args.peripheral)

    peers = []
    for index, name in enumerate(args.peer):
        transport = await open_transport(name)
        peers.append(transport)
        Controller(f"peer{index}", host_source=transport.source, host_sink=transport.sink, link=link)
        log(f"peer controller on {name}")
    log("ready")

    try:
        await asyncio.Event().wait()
    finally:
        for transport in peers:
            await transport.close()


if __name__ == "__main__":
    asyncio.run(main())
