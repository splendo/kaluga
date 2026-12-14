# Bluetooth testing

kaluga's Bluetooth client and server are exercised end to end by the fixtures in
`bluetooth/fixtures`: named scenarios run a kaluga client or server against test peers — the
Python `peripheral.py` / `central.py` over bumble, Chrome's simulated adapter, or a second
kaluga peer — on a real stack rather than mocks. `bluetooth/fixtures/README.md` documents the
scenarios, the peers and the generated Gradle tasks; start there.

The scenarios need a Bluetooth controller, and CI has no radio. The Android legs run on the
emulator's virtual radio; the macOS legs run on a software controller, with bluetoothd switched
to a bumble controller over FIFOs and the test peers on the same link. That is what
`script/run_with_virtual_mac_bluetooth.sh` sets up and `.github/workflows/macos_bluetooth_virtual.yaml`
runs, as the `MacVirtual` (the macOS test binary) and `MacVirtualXCTest` (a macOS XCTest host)
scenario tasks.

`.github/bt-virtual/` is the machinery that enables that software controller on a Mac: a
per-runner poke into bluetoothd, the bumble FIFO controller, a CoreBluetooth probe and the TCC
grant. It is low-level and self-contained, and you do not need to read it to work on the library,
the fixtures or the scenarios — the README and the workflow describe how it is invoked.
