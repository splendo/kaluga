"""HCI bridge that puts the Android emulator's Bluetooth stack on a controller on the air.

The emulator, started with `-packet-streamer-endpoint localhost:<port>`, takes this bridge for its netsim controller;
the bridge passes HCI between the emulator's stack and the controller `--controller` names, a bumble transport such as
`serial:/dev/cu.usbmodem0001`, which it opens with bumble's `resync` option. Start the bridge first: it prints
`listening on port <port>` once the emulator can connect.

The bridge answers some commands itself, as an LE-only controller does not answer them as Android's stack expects:

- the commands of `bridge-answers.json` next to this script, with status 0 and the return parameters there. Android's
  stack sends them as it brings Bluetooth up and restarts Bluetooth while they fail, and an LE-only controller does not
  support them.
- a command the controller rejects as unknown with Command Status: Android's stack waits for a Command Complete, so the
  bridge turns that status into one.
- LE Set Scan Enable, while it pauses the stack's scan around LE Create Connection: a controller may refuse to initiate
  while it scans, and Android's stack scans whenever an app does. The bridge stops the scan, sends the held connection
  request, answers the stack's scan commands meanwhile, and enables its scan again once the connection attempt ends.
- with `--refuse-connection-updates`, LE Connection Update, with Command Disallowed, and the other side's request to
  change the connection parameters, with a negative reply in place of the stack: the link keeps the parameters it was
  created with.

It writes one line per command, failed command and event to `--log` (advertising reports and completed packets left
out), and every packet to `--btsnoop`, which Wireshark reads.
"""

import argparse
import asyncio
import json
import os
import signal
import sys
import time

HERE = os.path.dirname(os.path.abspath(__file__))
ANSWERS = os.path.join(HERE, "bridge-answers.json")

COMMAND_PACKET = 0x01
ACL_DATA_PACKET = 0x02
EVENT_PACKET = 0x04

COMMAND_COMPLETE_EVENT = 0x0E
COMMAND_STATUS_EVENT = 0x0F
NUMBER_OF_COMPLETED_PACKETS_EVENT = 0x13
LE_META_EVENT = 0x3E
LE_CONNECTION_COMPLETE = 0x01
LE_ADVERTISING_REPORT = 0x02
LE_REMOTE_CONNECTION_PARAMETER_REQUEST = 0x06
LE_ENHANCED_CONNECTION_COMPLETE = 0x0A
LE_EXTENDED_ADVERTISING_REPORT = 0x0D

UNKNOWN_HCI_COMMAND_ERROR = 0x01
COMMAND_DISALLOWED_ERROR = 0x0C
UNACCEPTABLE_CONNECTION_PARAMETERS_ERROR = 0x3B

LE_SET_SCAN_ENABLE = 0x200C
LE_CREATE_CONNECTION = 0x200D
LE_CONNECTION_UPDATE = 0x2013
LE_REMOTE_CONNECTION_PARAMETER_REQUEST_NEGATIVE_REPLY = 0x2021


def controller_transport(spec):
    """The bumble transport to open for `spec`. A serial controller resynchronizes first: the process that had it before
    may have left it waiting for the rest of a command, and it then never answers the stack's reset."""
    if spec.startswith("serial:") and "resync" not in spec.split(",")[1:]:
        return spec + ",resync"
    return spec


def load_answers(path):
    """The opcode of each command the bridge answers itself, and the return parameters after the status it answers with."""
    with open(path) as file:
        table = json.load(file)
    return {int(opcode, 16): bytes.fromhex(parameters) for opcode, parameters in table["answers"].items()}


def command(opcode, parameters):
    return bytes([COMMAND_PACKET, opcode & 0xFF, opcode >> 8, len(parameters)]) + parameters


def command_complete(opcode, status, parameters=b""):
    body = bytes([1, opcode & 0xFF, opcode >> 8, status]) + parameters
    return bytes([EVENT_PACKET, COMMAND_COMPLETE_EVENT, len(body)]) + body


def command_status(opcode, status):
    body = bytes([status, 1, opcode & 0xFF, opcode >> 8])
    return bytes([EVENT_PACKET, COMMAND_STATUS_EVENT, len(body)]) + body


class Bridge:
    """Passes HCI packets between the stack (`from_host`, `to_host`) and the controller (`from_controller`,
    `to_controller`), answering what the module documentation lists."""

    def __init__(self, answers, refuse_connection_updates=False, to_host=None, to_controller=None, log=lambda message: None, name=lambda opcode: f"0x{opcode:04X}"):
        self.answers = answers
        self.refuse_connection_updates = refuse_connection_updates
        self.to_host = to_host
        self.to_controller = to_controller
        self.log = log
        self.name = name
        self.host_scan = b"\x00\x00"
        self.scan_paused = False
        self.held_connection = None
        self.own_commands = []

    def from_host(self, packet):
        if packet[0] == COMMAND_PACKET:
            opcode, parameters = packet[1] | packet[2] << 8, bytes(packet[4:])
            if opcode in self.answers:
                self.log(f"CMD  {self.name(opcode)} {parameters.hex()} -> answered by the bridge")
                self.to_host(command_complete(opcode, 0, self.answers[opcode]))
                return
            if opcode == LE_SET_SCAN_ENABLE:
                self.host_scan = parameters[:2]
                if self.scan_paused:
                    self.log(f"CMD  {self.name(opcode)} {parameters.hex()} -> answered by the bridge while it connects")
                    self.to_host(command_complete(opcode, 0))
                    return
            if opcode == LE_CONNECTION_UPDATE and self.refuse_connection_updates:
                self.log(f"CMD  {self.name(opcode)} {parameters.hex()} -> refused by the bridge")
                self.to_host(command_status(opcode, COMMAND_DISALLOWED_ERROR))
                return
            if opcode == LE_CREATE_CONNECTION and self.host_scan[:1] == b"\x01":
                self.log(f"CMD  {self.name(opcode)} {parameters.hex()} -> held while the bridge stops the scan")
                self.scan_paused = True
                self.held_connection = packet
                self.send_own(LE_SET_SCAN_ENABLE, b"\x00\x00")
                return
            self.log(f"CMD  {self.name(opcode)} {parameters.hex()}")
        self.to_controller(packet)

    def send_own(self, opcode, parameters):
        self.own_commands.append(opcode)
        self.log(f"CMD  {self.name(opcode)} {parameters.hex()} (the bridge's own)")
        self.to_controller(command(opcode, parameters))

    def from_controller(self, packet):
        if packet[0] == EVENT_PACKET:
            code = packet[1]
            if code in (COMMAND_COMPLETE_EVENT, COMMAND_STATUS_EVENT):
                if code == COMMAND_COMPLETE_EVENT:
                    opcode = packet[4] | packet[5] << 8
                    status = packet[6] if len(packet) > 6 else 0
                else:
                    status, opcode = packet[3], packet[5] | packet[6] << 8
                    if status == UNKNOWN_HCI_COMMAND_ERROR:
                        packet = command_complete(opcode, status)
                if self.own_commands and self.own_commands[0] == opcode:
                    self.own_commands.pop(0)
                    self.log(f"     {self.name(opcode)} status 0x{status:02X} (the bridge's own)")
                    if self.held_connection is not None:
                        held, self.held_connection = self.held_connection, None
                        self.log(f"CMD  {self.name(LE_CREATE_CONNECTION)} {bytes(held[4:]).hex()} (released)")
                        self.to_controller(held)
                    return
                if status:
                    self.log(f"     {self.name(opcode)} FAILED status 0x{status:02X}")
            elif code == LE_META_EVENT:
                subevent = packet[3]
                if subevent not in (LE_ADVERTISING_REPORT, LE_EXTENDED_ADVERTISING_REPORT):
                    self.log(f"EVT  LE 0x{subevent:02X} {bytes(packet[4:]).hex()}")
                if subevent == LE_REMOTE_CONNECTION_PARAMETER_REQUEST and self.refuse_connection_updates:
                    self.log("     refused by the bridge")
                    self.send_own(LE_REMOTE_CONNECTION_PARAMETER_REQUEST_NEGATIVE_REPLY, bytes(packet[4:6]) + bytes([UNACCEPTABLE_CONNECTION_PARAMETERS_ERROR]))
                    return
                if subevent in (LE_CONNECTION_COMPLETE, LE_ENHANCED_CONNECTION_COMPLETE) and self.scan_paused:
                    self.scan_paused = False
                    if self.host_scan[:1] == b"\x01":
                        self.send_own(LE_SET_SCAN_ENABLE, self.host_scan)
            elif code != NUMBER_OF_COMPLETED_PACKETS_EVENT:
                self.log(f"EVT  0x{code:02X} {bytes(packet[3:]).hex()}")
        self.to_host(packet)


async def run(arguments):
    # In controller mode bumble writes a netsim.ini into the temporary directory, where it would hide the running
    # netsimd from the peers on the virtual radio.
    os.makedirs(arguments.ini_directory, exist_ok=True)
    os.environ["TMPDIR"] = arguments.ini_directory
    from bumble import hci, transport
    from bumble.snoop import BtSnooper, Snooper

    start = time.monotonic()
    log_file = open(arguments.log, "w", buffering=1) if arguments.log else sys.stdout

    def log(message):
        log_file.write(f"{time.monotonic() - start:9.3f} {message}\n")

    def name(opcode):
        try:
            return hci.HCI_Command.command_name(opcode)
        except Exception:
            return f"0x{opcode:04X}"

    snoop_file = open(arguments.btsnoop, "wb") if arguments.btsnoop else None
    snooper = BtSnooper(snoop_file) if snoop_file else None

    def snooped(sink, direction):
        def send(packet):
            if snooper:
                snooper.snoop(packet, direction)
            sink.on_packet(packet)

        return send

    stopped = asyncio.get_running_loop().create_future()
    for signal_number in (signal.SIGINT, signal.SIGTERM):
        asyncio.get_running_loop().add_signal_handler(signal_number, lambda: stopped.done() or stopped.set_result(None))

    async with await transport.open_transport(controller_transport(arguments.controller)) as controller:
        log(f"controller open: {arguments.controller}")
        async with await transport.open_transport(f"android-netsim:_:{arguments.port},mode=controller") as host:
            bridge = Bridge(
                load_answers(ANSWERS),
                arguments.refuse_connection_updates,
                to_host=snooped(host.sink, Snooper.Direction.CONTROLLER_TO_HOST),
                to_controller=snooped(controller.sink, Snooper.Direction.HOST_TO_CONTROLLER),
                log=log,
                name=name,
            )

            class FromHost:
                def on_packet(self, packet):
                    bridge.from_host(packet)

            class FromController:
                def on_packet(self, packet):
                    bridge.from_controller(packet)

            host.source.set_packet_sink(FromHost())
            controller.source.set_packet_sink(FromController())
            print(f"listening on port {arguments.port}", flush=True)
            log(f"listening on port {arguments.port}")
            await asyncio.wait([stopped, asyncio.ensure_future(controller.source.terminated)], return_when=asyncio.FIRST_COMPLETED)
            log("controller closed" if not stopped.done() else "stopped")
    if snoop_file:
        snoop_file.close()
    if log_file is not sys.stdout:
        log_file.close()


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--controller", required=True, help="bumble transport of the controller, such as serial:/dev/cu.usbmodem0001")
    parser.add_argument("--port", type=int, default=8877, help="the port the emulator's packet streamer connects to")
    parser.add_argument("--log", help="the bridge's log (default stdout)")
    parser.add_argument("--btsnoop", help="where to write every packet as btsnoop")
    parser.add_argument("--ini-directory", default=os.path.join(os.getcwd(), "bridge-ini"), help="where bumble may write its netsim.ini")
    parser.add_argument("--refuse-connection-updates", action="store_true", help="keep each link at the parameters it was created with")
    asyncio.run(run(parser.parse_args()))


if __name__ == "__main__":
    main()
