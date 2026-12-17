"""Enumerate usable LAN IPv4 addresses for the 3DS receiver UI."""
from __future__ import annotations
import ipaddress
import socket
import psutil


def _priority(name: str) -> tuple[int, str]:
    value = name.casefold()
    if any(x in value for x in ("wifi", "wi-fi", "wlan", "wireless")) or value.startswith("wl"):
        return (0, value)
    if value.startswith(("eth", "en")) or "ethernet" in value:
        return (1, value)
    if any(x in value for x in ("wg", "tun", "tap", "vpn", "zero", "tailscale", "docker", "veth", "virbr")):
        return (3, value)
    return (2, value)


def available_ipv4_interfaces() -> list[tuple[str, str]]:
    """Return active, usable IPv4 interfaces, preferring Wi-Fi/Ethernet over VPNs."""
    try:
        addresses, statuses = psutil.net_if_addrs(), psutil.net_if_stats()
    except (OSError, RuntimeError, psutil.Error):
        return []
    results: list[tuple[str, str]] = []
    for name, entries in addresses.items():
        status = statuses.get(name)
        if status is not None and not status.isup:
            continue
        for entry in entries:
            if entry.family != socket.AF_INET:
                continue
            try:
                address = ipaddress.IPv4Address(entry.address)
            except ipaddress.AddressValueError:
                continue
            if address.is_loopback or address.is_link_local or address.is_unspecified or address.is_multicast:
                continue
            results.append((name, str(address)))
    return sorted(set(results), key=lambda item: (_priority(item[0]), item[1]))
