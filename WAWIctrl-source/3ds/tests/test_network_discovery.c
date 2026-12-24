#include "network_discovery.h"

#include <arpa/inet.h>
#include <assert.h>
#include <stdio.h>
#include <string.h>

static struct in_addr address(const char *text) {
    struct in_addr value;
    assert(inet_pton(AF_INET, text, &value) == 1);
    return value;
}

static void expect_address(const WawiDiscoverySubnet *subnet,
                           uint32_t index,
                           const char *expected) {
    struct in_addr result;
    assert(wawi_discovery_subnet_get_host(subnet, index, &result));
    assert(strcmp(inet_ntoa(result), expected) == 0);
}

int main(void) {
    WawiDiscoverySubnet subnet;

    /* A normal home/hotspot /24 scans every usable address except the 3DS. */
    assert(wawi_discovery_subnet_init(
        &subnet, address("192.168.7.2"), address("255.255.255.0"),
        WAWICTRL_DISCOVERY_MAX_HOSTS));
    assert(subnet.host_count == 254u);
    expect_address(&subnet, 0u, "192.168.7.1");
    expect_address(&subnet, 253u, "192.168.7.254");

    struct in_addr skipped;
    assert(!wawi_discovery_subnet_get_host(&subnet, 1u, &skipped));
    assert(!wawi_discovery_subnet_get_host(&subnet, 254u, &skipped));

    /* /23 remains within the explicit upper bound. */
    assert(wawi_discovery_subnet_init(
        &subnet, address("10.20.0.5"), address("255.255.254.0"),
        WAWICTRL_DISCOVERY_MAX_HOSTS));
    assert(subnet.host_count == 510u);
    expect_address(&subnet, 0u, "10.20.0.1");
    expect_address(&subnet, 509u, "10.20.1.254");

    /* Small valid subnets work; /31 and /32 have no usable peer range. */
    assert(wawi_discovery_subnet_init(
        &subnet, address("10.0.0.1"), address("255.255.255.252"),
        WAWICTRL_DISCOVERY_MAX_HOSTS));
    assert(subnet.host_count == 2u);
    assert(!wawi_discovery_subnet_init(
        &subnet, address("10.0.0.1"), address("255.255.255.254"),
        WAWICTRL_DISCOVERY_MAX_HOSTS));
    assert(!wawi_discovery_subnet_init(
        &subnet, address("10.0.0.1"), address("255.255.255.255"),
        WAWICTRL_DISCOVERY_MAX_HOSTS));

    /* Refuse malformed masks and avoid flooding a much larger LAN. */
    assert(!wawi_discovery_subnet_init(
        &subnet, address("192.168.1.10"), address("255.0.255.0"),
        WAWICTRL_DISCOVERY_MAX_HOSTS));
    assert(!wawi_discovery_subnet_init(
        &subnet, address("10.0.0.2"), address("255.255.0.0"),
        WAWICTRL_DISCOVERY_MAX_HOSTS));

    puts("IPv4 receiver-discovery subnet tests passed.");
    return 0;
}
