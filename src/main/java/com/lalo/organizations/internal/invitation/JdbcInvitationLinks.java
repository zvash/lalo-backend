package com.lalo.organizations.internal.invitation;

import com.lalo.organizations.*;
import com.lalo.organizations.internal.store.InvitationRepository;
import com.lalo.shared.OrgId;
import java.util.*;
import org.springframework.transaction.annotation.*;

@org.springframework.stereotype.Service
class JdbcInvitationLinks implements InvitationLinks {
    private final InvitationRepository repository;
    private final InvitationSettings settings;
    private final InvitationTokens tokens = new InvitationTokens();

    JdbcInvitationLinks(InvitationRepository repository, InvitationSettings settings) {
        this.repository = repository;
        this.settings = settings;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<InvitationLink> issueLink(OrgId org, UUID id, int sendNumber) {
        if (!repository.lock(org, id)) return Optional.empty();
        var token = tokens.next();
        return repository.issue(org, id, sendNumber, token.hash(), settings.link(token.value()));
    }
}
