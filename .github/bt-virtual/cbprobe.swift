// CoreBluetooth probe: reports manager state; with a target name, scans,
// connects, discovers services/characteristics and reads every readable one.
// usage: cbprobe [seconds] [peripheral-name]
import CoreBluetooth
import Foundation

setvbuf(stdout, nil, _IOLBF, 0)
let args = CommandLine.arguments
let seconds = args.count > 1 ? Double(args[1]) ?? 10 : 10
let target = args.count > 2 ? args[2] : nil

func log(_ s: String) { print("[\(String(format: "%.3f", Date().timeIntervalSince1970.truncatingRemainder(dividingBy: 1000)))] \(s)") }

func stateName(_ s: CBManagerState) -> String {
    switch s {
    case .unknown: return "unknown"
    case .resetting: return "resetting"
    case .unsupported: return "unsupported"
    case .unauthorized: return "unauthorized"
    case .poweredOff: return "poweredOff"
    case .poweredOn: return "poweredOn"
    @unknown default: return "raw(\(s.rawValue))"
    }
}

final class Probe: NSObject, CBCentralManagerDelegate, CBPeripheralDelegate {
    var central: CBCentralManager!
    var peripheral: CBPeripheral?
    var pendingReads = 0

    override init() {
        super.init()
        log("authorization=\(CBManager.authorization.rawValue) (0 notDetermined,1 restricted,2 denied,3 allowedAlways)")
        central = CBCentralManager(delegate: self, queue: nil)
    }

    func centralManagerDidUpdateState(_ c: CBCentralManager) {
        log("state=\(stateName(c.state)) authorization=\(CBManager.authorization.rawValue)")
        if c.state == .poweredOn, target != nil {
            log("scanning")
            c.scanForPeripherals(withServices: nil, options: [CBCentralManagerScanOptionAllowDuplicatesKey: false])
        }
    }

    func centralManager(_ c: CBCentralManager, didDiscover p: CBPeripheral, advertisementData: [String: Any], rssi: NSNumber) {
        let name = (advertisementData[CBAdvertisementDataLocalNameKey] as? String) ?? p.name ?? "?"
        log("discovered \(p.identifier) name=\(name) rssi=\(rssi) adv=\(advertisementData)")
        if let t = target, name == t, peripheral == nil {
            peripheral = p
            c.stopScan()
            log("connecting")
            c.connect(p, options: nil)
        }
    }

    func centralManager(_ c: CBCentralManager, didConnect p: CBPeripheral) {
        log("connected")
        p.delegate = self
        p.discoverServices(nil)
    }

    func centralManager(_ c: CBCentralManager, didFailToConnect p: CBPeripheral, error: Error?) {
        log("FAILED to connect: \(String(describing: error))")
        exit(3)
    }

    func centralManager(_ c: CBCentralManager, didDisconnectPeripheral p: CBPeripheral, error: Error?) {
        log("disconnected: \(String(describing: error))")
    }

    func peripheral(_ p: CBPeripheral, didDiscoverServices error: Error?) {
        log("services=\(p.services?.map { $0.uuid.uuidString } ?? []) error=\(String(describing: error))")
        for s in p.services ?? [] { p.discoverCharacteristics(nil, for: s) }
    }

    func peripheral(_ p: CBPeripheral, didDiscoverCharacteristicsFor s: CBService, error: Error?) {
        for ch in s.characteristics ?? [] {
            log("service \(s.uuid) characteristic \(ch.uuid) props=0x\(String(ch.properties.rawValue, radix: 16))")
            if ch.properties.contains(.read) {
                pendingReads += 1
                p.readValue(for: ch)
            }
        }
    }

    func peripheral(_ p: CBPeripheral, didUpdateValueFor ch: CBCharacteristic, error: Error?) {
        let v = ch.value ?? Data()
        log("READ \(ch.uuid) = \(v.map { String(format: "%02x", $0) }.joined()) \"\(String(decoding: v, as: UTF8.self))\" error=\(String(describing: error))")
        pendingReads -= 1
        if pendingReads == 0 {
            log("DONE all reads")
            central.cancelPeripheralConnection(p)
            DispatchQueue.main.asyncAfter(deadline: .now() + 1) { exit(0) }
        }
    }
}

let probe = Probe()
DispatchQueue.main.asyncAfter(deadline: .now() + seconds) {
    log("timeout; final state=\(stateName(probe.central.state))")
    exit(target == nil ? 0 : 2)
}
RunLoop.main.run()
