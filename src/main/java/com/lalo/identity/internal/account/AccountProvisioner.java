package com.lalo.identity.internal.account;

import com.lalo.identity.CurrentUser;
import com.lalo.identity.events.AccountEmailChanged;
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
            return existing(link.get(), claims);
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
        return reconcile(claims);
    }

    private CurrentUser existing(IdentityLinkRepository.Link link, AccountClaims claims) {
        requireActive(link);
        if (!link.sameEmail() || claims.issuedAt().isAfter(link.emailTokenIat())) {
            return transactions.execute(status -> reconcile(claims));
        }
        return accepted(link, link.email());
    }

    private CurrentUser reconcile(AccountClaims claims) {
        var link = links.lock(claims.issuer(), claims.subject(), claims.email());
        requireActive(link);
        if (!claims.issuedAt().isAfter(link.emailTokenIat())) {
            if (!link.sameEmail()) {
                throw new InvalidBearerTokenException("Invalid account.");
            }
            return accepted(link, link.email());
        }

        var address = links.advanceEmail(link.userId(), claims.email(), claims.issuedAt());
        if (address.version() > link.emailVersion()) {
            events.publishEvent(new AccountEmailChanged(link.userId(), address.email(), address.version()));
        }
        return accepted(link, address.email());
    }

    private static void requireActive(IdentityLinkRepository.Link link) {
        if (!link.status().equals("ACTIVE")) {
            throw new InvalidBearerTokenException("Invalid account.");
        }
    }

    private CurrentUser accepted(IdentityLinkRepository.Link link, String email) {
        if (link.touchDue()) {
            links.touch(link.userId());
        }
        return new CurrentUser(link.userId(), email);
    }
}
