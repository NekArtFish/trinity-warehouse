package com.warehouse.service.importer;

import java.io.InputStream;

public interface PriceListParser {
    ParsedPriceList parse(InputStream inputStream, String originalFilename);
}
