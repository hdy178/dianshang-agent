package com.macro.mall.agent.api;

import com.macro.mall.common.exception.ApiException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class LegacyHostTestController {

    @GetMapping("/legacy/failure")
    String fail() {
        throw new ApiException("legacy-handler");
    }
}
