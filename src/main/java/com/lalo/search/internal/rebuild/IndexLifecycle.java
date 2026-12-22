package com.lalo.search.internal.rebuild;

import com.lalo.search.internal.index.IndexKind;
import com.lalo.search.internal.index.IndexState;
import com.lalo.search.internal.index.IndexVersions;
import com.lalo.search.internal.index.RebuildStatus;
import com.lalo.search.internal.store.IndexStateRepository;
import com.lalo.shared.OrgId;
import java.util.HashSet;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Every step that changes a version or the alias holds the row lock of that index, so two instances agree.
 *  Listeners read the same row without waiting. */
@Service
public class IndexLifecycle {
    private final IndexStateRepository states;
    private final IndexVersions versions;

    IndexLifecycle(IndexStateRepository states, IndexVersions versions) {
        this.states = states;
        this.versions = versions;
    }

    @Transactional(readOnly = true)
    public List<IndexState> all() {
        return states.all();
    }

    @Transactional
    public void ensure(IndexKind kind) {
        versions.ensure(kind, states.lock(kind).currentVersion());
    }

    /** Starts a rebuild. A running one stays as it is, so a repeated request is harmless. */
    @Transactional
    public IndexState start(IndexKind kind) {
        var state = states.lock(kind);
        if (state.status() == RebuildStatus.RUNNING) return state;
        versions.ensure(kind, state.currentVersion());
        // Create the target before listeners can see RUNNING. They write to it from the next event on.
        versions.create(kind, state.nextVersion());
        states.update(kind, state.currentVersion(), RebuildStatus.RUNNING, null);
        return states.find(kind);
    }

    @Transactional
    public void advance(IndexState running, OrgId finished) {
        states.update(running.kind(), running.currentVersion(), RebuildStatus.RUNNING, finished);
    }

    /** Publishes the new version. After a crash between the alias move and the commit, the next run repeats both. */
    @Transactional
    public void finish(IndexKind kind) {
        var state = states.lock(kind);
        if (state.status() != RebuildStatus.RUNNING) return;
        versions.refresh(kind, state.nextVersion());
        versions.publish(kind, state.nextVersion());
        states.update(kind, state.nextVersion(), RebuildStatus.IDLE, null);
    }

    @Transactional
    public void fail(IndexKind kind) {
        var state = states.lock(kind);
        if (state.status() == RebuildStatus.RUNNING)
            states.update(kind, state.currentVersion(), RebuildStatus.FAILED, state.cursor());
    }

    /** Old versions stay until the nightly job, so searches that started before the alias moved can finish. */
    @Transactional
    public void retire(IndexKind kind) {
        versions.retireOthers(kind, new HashSet<>(states.lock(kind).writeVersions()));
    }
}
