package com.forpay.account;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
class LegacyAccountImporter implements ApplicationRunner {
    private final AccountService accounts;
    private final LedgerClient ledger;

    LegacyAccountImporter(AccountService accounts, LedgerClient ledger) {
        this.accounts = accounts;
        this.ledger = ledger;
    }

    @Override
    public void run(ApplicationArguments args) {
        accounts.importLegacyAccounts(ledger.getLegacyAccounts());
    }
}
