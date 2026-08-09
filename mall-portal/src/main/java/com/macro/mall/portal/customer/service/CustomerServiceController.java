package com.macro.mall.portal.customer.service;

import static com.macro.mall.portal.customer.service.CustomerServiceModels.*;

import com.macro.mall.common.api.CommonResult;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/customer-service")
public class CustomerServiceController {

    private final CustomerServiceService service;

    public CustomerServiceController(CustomerServiceService service) {
        this.service = service;
    }

    @PostMapping("/conversations")
    @ResponseStatus(HttpStatus.CREATED)
    public CommonResult<ConversationView> createConversation(@Valid @RequestBody ConversationRequest request) {
        return CommonResult.success(service.createConversation(request));
    }

    @GetMapping("/conversations/{conversationId}")
    public CommonResult<ConversationView> conversation(@PathVariable long conversationId) {
        return CommonResult.success(service.conversation(conversationId));
    }

    @GetMapping("/conversations/{conversationId}/messages")
    public CommonResult<List<MessageView>> messages(@PathVariable long conversationId) {
        return CommonResult.success(service.messages(conversationId));
    }

    @PostMapping("/conversations/{conversationId}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    public CommonResult<MessageView> sendMessage(
            @PathVariable long conversationId,
            @Valid @RequestBody MessageRequest request) {
        return CommonResult.success(service.sendMessage(conversationId, request));
    }

    @GetMapping("/shops/{shopId}/queue")
    public CommonResult<List<ConversationView>> queue(@PathVariable long shopId) {
        return CommonResult.success(service.queue(shopId));
    }

    @PostMapping("/conversations/{conversationId}/accept")
    public CommonResult<ConversationView> accept(@PathVariable long conversationId) {
        return CommonResult.success(service.accept(conversationId));
    }

    @PostMapping("/conversations/{conversationId}/transfer")
    public CommonResult<ConversationView> transfer(
            @PathVariable long conversationId,
            @Valid @RequestBody TransferRequest request) {
        return CommonResult.success(service.transfer(conversationId, request));
    }

    @PostMapping("/conversations/{conversationId}/close")
    public CommonResult<ConversationView> close(
            @PathVariable long conversationId,
            @Valid @RequestBody CloseRequest request) {
        return CommonResult.success(service.close(conversationId, request.reason()));
    }

    @PostMapping("/conversations/{conversationId}/offline-ticket")
    public CommonResult<OfflineTicketView> escalateOffline(@PathVariable long conversationId) {
        return CommonResult.success(service.escalateOffline(conversationId));
    }
}
