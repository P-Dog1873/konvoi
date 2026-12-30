// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

using System; using System.Collections.Concurrent; using System.Collections.Generic; using System.IO; using System.Linq; using System.Text; using System.Threading;
using Windows.Foundation; using Windows.Storage.Streams;
using Windows.Devices.Bluetooth; using Windows.Devices.Bluetooth.Advertisement; using Windows.Devices.Bluetooth.GenericAttributeProfile; using Windows.Devices.Enumeration;
// Passes frames between a MeshCore board and another program: one hex line per frame. The first line is the PIN, empty if paired.
// Lets only "app start", "send raw data" and "read statistics" through. With "radio" as second argument also a change of
// the radio settings, but only to European frequencies.
class Bridge {
  static void Log(string t) { Console.Error.WriteLine(t); }
  static int Main(string[] args) {
    string pin = Console.ReadLine(); ulong address = 0; var found = new ManualResetEvent(false);
    var w = new BluetoothLEAdvertisementWatcher(); w.ScanningMode = BluetoothLEScanningMode.Active;
    w.Received += (s, e) => { if (address == 0 && e.Advertisement.LocalName == args[0]) { address = e.BluetoothAddress; Log(args[0] + " " + e.RawSignalStrengthInDBm + " dBm bluetooth"); found.Set(); } };
    w.Start(); bool ok = found.WaitOne(25000); w.Stop(); if (!ok) { Log("no board"); return 1; }
    var device = BluetoothLEDevice.FromBluetoothAddressAsync(address).Done(); var pairing = device.DeviceInformation.Pairing;
    if (!pairing.IsPaired) {
      if (string.IsNullOrEmpty(pin)) { Log("PIN needed"); return 2; }
      var pre = device.GetGattServicesForUuidAsync(Guid.Parse("6E400001-B5A3-F393-E0A9-E50E24DCCA9E"), BluetoothCacheMode.Uncached).Done(); Log("connect first: " + pre.Status + ", " + device.ConnectionStatus + ", can pair " + pairing.CanPair);
      if (pre.Status != GattCommunicationStatus.Success) return 6;
      pairing.Custom.PairingRequested += (s, a) => { Log("asks for " + a.PairingKind); a.Accept(pin); };
      var r = pairing.Custom.PairAsync(DevicePairingKinds.ProvidePin, DevicePairingProtectionLevel.EncryptionAndAuthentication).Done();
      Log("pairing: " + r.Status); if (r.Status != DevicePairingResultStatus.Paired) return 2;
    }
    GattDeviceServicesResult services = null;
    for (int i = 0; i < 8; i++) { services = device.GetGattServicesForUuidAsync(Guid.Parse("6E400001-B5A3-F393-E0A9-E50E24DCCA9E"), BluetoothCacheMode.Uncached).Done(); if (services.Services.Count > 0) break; Log("attempt " + (i + 1) + ": " + services.Status); Thread.Sleep(1500); }
    device.ConnectionStatusChanged += (s, a) => Log("connection " + s.ConnectionStatus);
    if (services.Services.Count == 0) { Log("no service " + services.Status); return 3; }
    var all = services.Services[0].GetCharacteristicsAsync(BluetoothCacheMode.Uncached).Done().Characteristics;
    var input = all.First(c => c.Uuid.ToString().StartsWith("6e400002")); var output = all.First(c => c.Uuid.ToString().StartsWith("6e400003"));
    var gate = new object();
    output.ValueChanged += (s, a) => { var h = BitConverter.ToString(Tools.Bytes(a.CharacteristicValue)).Replace("-", ""); lock (gate) { Console.Out.WriteLine(h); Console.Out.Flush(); } };
    var n = output.WriteClientCharacteristicConfigurationDescriptorAsync(GattClientCharacteristicConfigurationDescriptorValue.Notify).Done(); Log("notify " + n);
    lock (gate) { Console.Out.WriteLine("OPEN"); Console.Out.Flush(); }
    string line;
    while ((line = Console.ReadLine()) != null && line != "") {
      var b = Enumerable.Range(0, line.Length / 2).Select(i => Convert.ToByte(line.Substring(2 * i, 2), 16)).ToArray();
      bool isRadio = b[0] == 11 && b.Length == 11 && args.Length > 1 && args[1] == "radio" && BitConverter.ToUInt32(b, 1) >= 863000 && BitConverter.ToUInt32(b, 1) <= 870000;
      if (b[0] != 1 && b[0] != 25 && b[0] != 56 && !isRadio) { Log("refused command " + b[0]); continue; }
      var s = input.WriteValueAsync(Tools.Buffer(b), GattWriteOption.WriteWithResponse).Done(); if (s != GattCommunicationStatus.Success) { Log("write " + s); return 5; }
    }
    GC.KeepAlive(output); GC.KeepAlive(all); // without that the garbage collector ends the reception
    services.Services[0].Dispose(); device.Dispose(); return 0;
  }
}
static class Tools {
  public static T Done<T>(this IAsyncOperation<T> op) { for (int i = 0; op.Status == AsyncStatus.Started && i < 7000; i++) Thread.Sleep(5);
    if (op.Status != AsyncStatus.Completed) throw new Exception("not done: " + op.Status + " " + op.ErrorCode); return op.GetResults(); }
  public static byte[] Bytes(IBuffer b) { var r = DataReader.FromBuffer(b); var x = new byte[b.Length]; r.ReadBytes(x); return x; }
  public static IBuffer Buffer(byte[] x) { var w = new DataWriter(); w.WriteBytes(x); return w.DetachBuffer(); }
}
