package com.lalo.identity.internal.account;

import com.lalo.identity.CurrentUser;
import com.lalo.identity.events.AccountProvisioned;
import com.lalo.identity.internal.store.IdentityLinkRepository;
import com.lalo.shared.UserId;
import com.lalo.shared.UuidV7;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class AccountProvisioner {
    private final IdentityLinkRepository links;
    private final UuidV7 ids;
    private final TransactionTemplate transactions;
    private final ApplicationEventPublisher events;

    AccountProvisioner(
            IdentityLinkRepository links,
            UuidV7 ids,
            TransactionTemplate transactions,
            ApplicationEventPublisher events) {
        this.links = links;
        this.ids = ids;
        this.transactions = transactions;
        this.events = events;
    }

    CurrentUser resolve(AccountClaims claims) {
        var link = links.find(claims.issuer(), claims.subject(), claims.email());
        if (link.isPresent()) {
            return existing(link.get());
        }
        return transactions.execute(status -> provision(claims));
    }

    private CurrentUser provision(AccountClaims claims) {
        var id = new UserId(ids.generateId());
        if (links.insert(id, claims.issuer(), claims.subject(), claims.email(), claims.issuedAt())) {
            events.publishEvent(new AccountProvisioned(id, claims.email(), claims.fullName(), claims.locale()));
            return new CurrentUser(id, claims.email());
        }
        // READ COMMITTED gives this statement a fresh snapshot after the winning insert commits.
        return existing(
                links.find(claims.issuer(), claims.subject(), claims.email()).orElseThrow());
    }

    private CurrentUser existing(IdentityLinkRepository.Link link) {
        // Until versioned email changes land, never authenticate with a conflicting address.
        if (!link.status().equals("ACTIVE") || !link.sameEmail()) {
            throw new InvalidBearerTokenException("Invalid account.");
        }
        if (link.touchDue()) {
            links.touch(link.userId());
        }
        return new CurrentUser(link.userId(), link.email());
    }
}
