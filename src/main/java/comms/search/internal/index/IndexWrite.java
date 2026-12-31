package comms.search.internal.index;

import comms.chat.ExportedMessage;
import comms.organizations.DirectoryMember;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import org.jspecify.annotations.Nullable;

/** One absolute change to one document. A null document deletes it. The version decides which change wins. */
public record IndexWrite(
        WorkspaceId workspaceId,
        String id,
        long version,
        @Nullable IndexDocument document) {

    public static IndexWrite put(WorkspaceId workspace, DirectoryMember member, long version) {
        return new IndexWrite(
                workspace, memberId(workspace, member.userId()), version, MemberDocument.of(workspace, member));
    }

    public static IndexWrite remove(WorkspaceId workspace, UserId user, long version) {
        return new IndexWrite(workspace, memberId(workspace, user), version, null);
    }

    /** A deleted message becomes a delete with its own, higher version (TRD 11.4). */
    public static IndexWrite of(WorkspaceId workspace, ExportedMessage message) {
        return new IndexWrite(
                workspace,
                message.id().toString(),
                message.version(),
                message.deleted() ? null : MessageDocument.of(workspace, message));
    }

    private static String memberId(WorkspaceId workspace, UserId user) {
        return workspace.value() + ":" + user.value();
    }
}
