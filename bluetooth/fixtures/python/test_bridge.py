"""Runs HCI packets through the bridge between the emulator's stack and a controller: python -m unittest test_bridge"""

import unittest

import bridge
from bridge import Bridge, command, command_complete, command_status

LE_SET_SCAN_PARAMETERS = 0x200B
READ_LOCAL_NAME = 0x0C14
WRITE_VOICE_SETTING = 0x0C26
SCAN_ON = bytes([1, 0])
CREATE_CONNECTION_PARAMETERS = bytes(25)


def le_event(subevent, parameters=b""):
    body = bytes([subevent]) + parameters
    return bytes([bridge.EVENT_PACKET, bridge.LE_META_EVENT, len(body)]) + body


class BridgeTest(unittest.TestCase):
    def setUp(self):
        self.host, self.controller = [], []
        self.bridge = self.bridge_with()

    def bridge_with(self, refuse_connection_updates=False):
        return Bridge(
            bridge.load_answers(bridge.ANSWERS),
            refuse_connection_updates,
            to_host=self.host.append,
            to_controller=self.controller.append,
        )

    def test_passes_what_it_does_not_answer(self):
        scan_parameters = command(LE_SET_SCAN_PARAMETERS, bytes(7))
        acl = bytes([bridge.ACL_DATA_PACKET, 0x40, 0x00, 0x01, 0x00, 0x00])
        self.bridge.from_host(scan_parameters)
        self.bridge.from_host(acl)
        complete = command_complete(LE_SET_SCAN_PARAMETERS, 0)
        self.bridge.from_controller(complete)
        self.bridge.from_controller(acl)
        self.assertEqual([scan_parameters, acl], self.controller)
        self.assertEqual([complete, acl], self.host)

    def test_answers_the_commands_of_its_table(self):
        answers = bridge.load_answers(bridge.ANSWERS)
        self.bridge.from_host(command(READ_LOCAL_NAME, b""))
        self.assertEqual([], self.controller)
        self.assertEqual([command_complete(READ_LOCAL_NAME, 0, answers[READ_LOCAL_NAME])], self.host)
        self.assertTrue(answers[READ_LOCAL_NAME].startswith(b"bumble-bridge"))

    def test_turns_an_unknown_command_status_into_a_command_complete(self):
        self.bridge.from_host(command(WRITE_VOICE_SETTING, bytes(2)))
        self.bridge.from_controller(command_status(WRITE_VOICE_SETTING, bridge.UNKNOWN_HCI_COMMAND_ERROR))
        self.assertEqual([command_complete(WRITE_VOICE_SETTING, bridge.UNKNOWN_HCI_COMMAND_ERROR)], self.host)

    def test_passes_another_command_status(self):
        status = command_status(bridge.LE_CREATE_CONNECTION, 0)
        self.bridge.from_controller(status)
        self.assertEqual([status], self.host)

    def test_connects_without_the_hosts_scan_running(self):
        self.bridge.from_host(command(bridge.LE_SET_SCAN_ENABLE, SCAN_ON))
        self.bridge.from_controller(command_complete(bridge.LE_SET_SCAN_ENABLE, 0))
        self.controller.clear()
        self.host.clear()

        create = command(bridge.LE_CREATE_CONNECTION, CREATE_CONNECTION_PARAMETERS)
        self.bridge.from_host(create)
        self.assertEqual([command(bridge.LE_SET_SCAN_ENABLE, bytes(2))], self.controller)

        # The bridge's own scan stop is not the host's to see; the held request follows it.
        self.bridge.from_controller(command_complete(bridge.LE_SET_SCAN_ENABLE, 0))
        self.assertEqual([], self.host)
        self.assertEqual(create, self.controller[-1])

        # The host's scan commands while the bridge connects are answered by the bridge, which keeps the last.
        self.bridge.from_host(command(bridge.LE_SET_SCAN_ENABLE, bytes(2)))
        self.bridge.from_host(command(bridge.LE_SET_SCAN_ENABLE, SCAN_ON))
        self.assertEqual([command_complete(bridge.LE_SET_SCAN_ENABLE, 0)] * 2, self.host)
        self.assertEqual(2, len(self.controller))

        connected = le_event(bridge.LE_ENHANCED_CONNECTION_COMPLETE, bytes(30))
        self.bridge.from_controller(connected)
        self.assertEqual(connected, self.host[-1])
        self.assertEqual(command(bridge.LE_SET_SCAN_ENABLE, SCAN_ON), self.controller[-1])
        self.bridge.from_controller(command_complete(bridge.LE_SET_SCAN_ENABLE, 0))
        self.assertEqual(connected, self.host[-1])

    def test_connects_at_once_without_a_scan(self):
        create = command(bridge.LE_CREATE_CONNECTION, CREATE_CONNECTION_PARAMETERS)
        self.bridge.from_host(create)
        self.assertEqual([create], self.controller)
        self.bridge.from_controller(le_event(bridge.LE_CONNECTION_COMPLETE, bytes(18)))
        self.assertEqual([create], self.controller)

    def test_resynchronizes_a_serial_controller(self):
        self.assertEqual("serial:/dev/cu.usbmodem1,resync", bridge.controller_transport("serial:/dev/cu.usbmodem1"))
        self.assertEqual("serial:/dev/cu.usbmodem1,1000000,resync", bridge.controller_transport("serial:/dev/cu.usbmodem1,1000000,resync"))
        self.assertEqual("tcp-client:127.0.0.1:1234", bridge.controller_transport("tcp-client:127.0.0.1:1234"))

    def test_refuses_connection_updates_when_asked(self):
        update = command(bridge.LE_CONNECTION_UPDATE, bytes(14))
        self.bridge.from_host(update)
        self.assertEqual([update], self.controller)

        refusing = self.bridge_with(refuse_connection_updates=True)
        self.controller.clear()
        refusing.from_host(update)
        self.assertEqual([], self.controller)
        self.assertEqual([command_status(bridge.LE_CONNECTION_UPDATE, bridge.COMMAND_DISALLOWED_ERROR)], self.host)

    def test_refuses_the_other_sides_connection_parameter_requests_when_asked(self):
        request = le_event(bridge.LE_REMOTE_CONNECTION_PARAMETER_REQUEST, bytes([0x40, 0x00]) + bytes(8))
        self.bridge.from_controller(request)
        self.assertEqual([request], self.host)

        refusing = self.bridge_with(refuse_connection_updates=True)
        self.host.clear()
        refusing.from_controller(request)
        negative_reply = command(bridge.LE_REMOTE_CONNECTION_PARAMETER_REQUEST_NEGATIVE_REPLY, bytes([0x40, 0x00, bridge.UNACCEPTABLE_CONNECTION_PARAMETERS_ERROR]))
        self.assertEqual([negative_reply], self.controller)
        refusing.from_controller(command_complete(bridge.LE_REMOTE_CONNECTION_PARAMETER_REQUEST_NEGATIVE_REPLY, 0, bytes([0x40, 0x00])))
        self.assertEqual([], self.host)


if __name__ == "__main__":
    unittest.main()
