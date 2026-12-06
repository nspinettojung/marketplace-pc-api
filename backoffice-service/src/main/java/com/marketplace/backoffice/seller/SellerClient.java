package com.marketplace.backoffice.seller;

import java.util.Collection;
import java.util.List;

public interface SellerClient {

    /**
     * Datos de los vendedores indicados. Los ids desconocidos se omiten.
     */
    List<SellerSnapshot> byIds(Collection<String> ids);
}
