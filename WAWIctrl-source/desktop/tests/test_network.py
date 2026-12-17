import socket
import unittest
from types import SimpleNamespace
from unittest.mock import patch
from wawictrl_desktop.network import available_ipv4_interfaces


class NetworkInterfaceTests(unittest.TestCase):
    def test_filters_loopback_and_prefers_wifi_over_vpn(self):
        addresses = {
            "lo": [SimpleNamespace(family=socket.AF_INET, address="127.0.0.1")],
            "wg0": [SimpleNamespace(family=socket.AF_INET, address="10.8.0.2")],
            "enp2s0": [SimpleNamespace(family=socket.AF_INET, address="192.168.1.10")],
            "wlp3s0": [SimpleNamespace(family=socket.AF_INET, address="192.168.1.20")],
        }
        statuses = {name: SimpleNamespace(isup=True) for name in addresses}
        with patch("wawictrl_desktop.network.psutil.net_if_addrs", return_value=addresses), patch(
            "wawictrl_desktop.network.psutil.net_if_stats", return_value=statuses
        ):
            self.assertEqual(
                [("wlp3s0", "192.168.1.20"), ("enp2s0", "192.168.1.10"), ("wg0", "10.8.0.2")],
                available_ipv4_interfaces(),
            )

    def test_ignores_down_interfaces_and_link_local_addresses(self):
        addresses = {
            "wlan0": [SimpleNamespace(family=socket.AF_INET, address="169.254.1.5")],
            "eth0": [SimpleNamespace(family=socket.AF_INET, address="192.168.0.3")],
        }
        statuses = {"wlan0": SimpleNamespace(isup=False), "eth0": SimpleNamespace(isup=True)}
        with patch("wawictrl_desktop.network.psutil.net_if_addrs", return_value=addresses), patch(
            "wawictrl_desktop.network.psutil.net_if_stats", return_value=statuses
        ):
            self.assertEqual([("eth0", "192.168.0.3")], available_ipv4_interfaces())


if __name__ == "__main__":
    unittest.main()
