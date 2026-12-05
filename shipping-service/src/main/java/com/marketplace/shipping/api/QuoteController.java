package com.marketplace.shipping.api;

import com.marketplace.shipping.service.QuoteEngine;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/shipping")
public class QuoteController {

    private final QuoteEngine quotes;

    public QuoteController(QuoteEngine quotes) {
        this.quotes = quotes;
    }

    @PostMapping("/quotes")
    public QuoteEngine.Quote quote(@RequestBody QuoteEngine.QuoteRequest request) {
        return quotes.quote(request);
    }
}
