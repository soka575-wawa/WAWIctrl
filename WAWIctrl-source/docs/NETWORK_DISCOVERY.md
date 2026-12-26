# Receiver discovery on local Wi-Fi

WAWIctrl discovery is a **local IPv4 UDP exchange**, not Bluetooth, mDNS or an Internet service.

## What the 3DS sends

The 3DS reads its current local IPv4 address and subnet mask, then sends a small unicast discovery request (`3DCD`) to candidate host addresses on that subnet, targeting UDP **4950**. A receiver listening on UDP 4950 answers with `3DCR` to the exact source IP and source port used by the 3DS. The 3DS listens on a local UDP source port in the **4951–4958** range. If the unicast scan finds nothing, current builds also try a directed subnet-broadcast fallback.

The scanner intentionally refuses subnets with more than **1,022 usable host addresses** (larger than a /22). In that case the app should show that automatic scanning is unavailable; use manual IP entry or a smaller LAN subnet.

Android and Desktop receivers use the same UDP listener for controller packets and discovery replies. No Internet port forwarding is needed or recommended.

## Router settings to check first

Because discovery works through a phone hotspot but not through a home Wi-Fi network, check these router settings before changing WAWIctrl:

1. **Disable AP isolation / client isolation / wireless isolation / WLAN partition / privacy separator** for the SSID. The router must allow one wireless client to send packets directly to another client on the same LAN.
2. **Do not use a guest or isolated IoT SSID.** Put the 3DS and receiver on the main home LAN. Guest-network settings often block access to other local devices even when both devices have Internet.
3. **Keep both devices in the same IPv4 subnet and VLAN.** A shared Wi-Fi name does not prove that clients are on the same LAN; mesh systems and multi-SSID setups may segment them.
4. If the router has an internal WLAN-to-LAN/LAN-to-WLAN firewall, permit local peer traffic. Discovery uses UDP destination port **4950** and replies to the 3DS's ephemeral discovery source port **4951–4958**.
5. A setting named **block broadcast / multicast** can prevent the fallback probe, but it is not the first suspect: normal discovery is unicast. Client isolation or VLAN separation is more likely when both devices are on Wi-Fi.

Do **not** enable DMZ, expose UDP 4950 to the Internet, or create WAN port forwarding. Discovery and controller traffic are intended to stay on the trusted local network.

## Check the actual addresses

Compare the receiver's displayed IPv4 address and the 3DS local IP/subnet. On a typical /24 LAN they might look like `192.168.1.20` and `192.168.1.35`, with mask `255.255.255.0`. The first three octets matching is only a quick clue; the subnet mask determines the actual network.

If the network uses a mask wider than /22 (for example `255.255.0.0` or `255.0.0.0`), automatic discovery is intentionally disabled to avoid sending thousands of probes. Manual IP/port entry remains available.

## Separate discovery from general connectivity

- First try entering the receiver IP manually in the 3DS and check whether controller packets and ACK confirmation work.
- If manual connection also fails on home Wi-Fi but works on the hotspot, the router is blocking general peer-to-peer traffic or separating the clients.
- If manual connection works but automatic discovery fails, the router/firewall is likely filtering the discovery request or its reply to ports 4951–4958; check client isolation and internal UDP rules.
- If Android is the receiver, make sure its UDP service reports that it is listening on port 4950.
- If Windows is the receiver, allow **WAWIctrl for Windows** through Windows Firewall on the **Private** network profile and allow inbound UDP 4950. Do not open it on Public networks unless you understand the risk.
- On Linux, check the host firewall for inbound UDP 4950 on the active LAN interface.

If you share the router make/model (and whether the receiver is Android, Windows or Linux), the exact menu labels can be narrowed down. Router firmware uses different names for the same isolation setting.
