#include "network_discovery.h"

#include <arpa/inet.h>

bool wawi_discovery_subnet_init(WawiDiscoverySubnet *subnet,
                                struct in_addr local_address,
                                struct in_addr netmask,
                                uint32_t max_hosts) {
    if (!subnet) return false;

    const uint32_t local_host = ntohl(local_address.s_addr);
    const uint32_t mask_host = ntohl(netmask.s_addr);
    const uint32_t host_mask = ~mask_host;

    /* A valid IPv4 netmask has contiguous one bits followed by zero bits. */
    if ((host_mask & (host_mask + 1u)) != 0u || host_mask < 3u) return false;

    const uint32_t host_count = host_mask - 1u;
    if (host_count > max_hosts) return false;

    subnet->network_address_host = local_host & mask_host;
    subnet->host_mask_host = host_mask;
    subnet->local_address_host = local_host;
    subnet->host_count = host_count;
    return true;
}

bool wawi_discovery_subnet_get_host(const WawiDiscoverySubnet *subnet,
                                    uint32_t index,
                                    struct in_addr *host_address) {
    if (!subnet || !host_address || index >= subnet->host_count) return false;

    const uint32_t host_part = index + 1u;
    const uint32_t candidate = subnet->network_address_host | host_part;
    if (candidate == subnet->local_address_host) return false;

    host_address->s_addr = htonl(candidate);
    return true;
}
