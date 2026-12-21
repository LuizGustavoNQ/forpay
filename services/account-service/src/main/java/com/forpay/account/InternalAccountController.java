package com.forpay.account;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/v1/accounts")
class InternalAccountController {
    private final AccountService accounts;

    InternalAccountController(AccountService accounts) {
        this.accounts = accounts;
    }

    @GetMapping("/{id}")
    @ResponseStatus(HttpStatus.OK)
    AccountService.InternalAccount get(@PathVariable UUID id) {
        return accounts.getInternal(id);
    }
}
