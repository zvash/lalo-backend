package comms.search.internal.index;

import comms.chat.ExportedMessage;
import comms.organizations.DirectoryMember;
import comms.shared.OrgId;
import comms.shared.UserId;
import org.jspecify.annotations.Nullable;

/** One absolute change to one document. A null document deletes it. The version decides which change wins. */
public record IndexWrite(
        OrgId orgId, String id, long version, @Nullable IndexDocument document) {

    public static IndexWrite put(OrgId org, DirectoryMember member, long version) {
        return new IndexWrite(org, memberId(org, member.userId()), version, MemberDocument.of(org, member));
    }

    public static IndexWrite remove(OrgId org, UserId user, long version) {
        return new IndexWrite(org, memberId(org, user), version, null);
    }

    /** A deleted message becomes a delete with its own, higher version (TRD 11.4). */
    public static IndexWrite of(OrgId org, ExportedMessage message) {
        return new IndexWrite(
                org,
                message.id().toString(),
                message.version(),
                message.deleted() ? null : MessageDocument.of(org, message));
    }

    private static String memberId(OrgId org, UserId user) {
        return org.value() + ":" + user.value();
    }
}
