#ifndef WAWICTRL_NETWORK_DISCOVERY_H
#define WAWICTRL_NETWORK_DISCOVERY_H

#include <stdbool.h>
#include <stdint.h>
#include <netinet/in.h>

/* Keep automatic probes bounded on unusually large LANs. /22 fits exactly. */
#define WAWICTRL_DISCOVERY_MAX_HOSTS 1022u

typedef struct {
    uint32_t network_address_host;
    uint32_t host_mask_host;
    uint32_t local_address_host;
    uint32_t host_count;
} WawiDiscoverySubnet;

/* Reject non-contiguous masks, point-to-point networks and oversized subnets. */
bool wawi_discovery_subnet_init(WawiDiscoverySubnet *subnet,
                                struct in_addr local_address,
                                struct in_addr netmask,
                                uint32_t max_hosts);

/* Returns false for an out-of-range index or the local 3DS address itself. */
bool wawi_discovery_subnet_get_host(const WawiDiscoverySubnet *subnet,
                                    uint32_t index,
                                    struct in_addr *host_address);

#endif
