package com.aulaquest.economy.spi;

import java.util.UUID;

/** @param repeated la orden ya había entregado este ítem */
public record ItemReceipt(UUID itemId, boolean repeated) {
}
