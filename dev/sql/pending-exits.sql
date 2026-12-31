-- Owner session. Expect 0: no non-current ACTIVE group row (Q1): the person is not an active member,
-- or the row is older than the current membership.
select count(*) from chat.conversation_member m
  join chat.conversation c on c.id = m.conversation_id and c.workspace_id = m.workspace_id
  left join org.workspace_member o on o.workspace_id = m.workspace_id and o.user_id = m.user_id and o.status = 'ACTIVE'
  left join org.organization_member a on a.org_id=o.org_id and a.user_id=o.user_id and a.status='ACTIVE'
 where c.kind = 'GROUP' and c.status = 'ACTIVE' and m.status = 'ACTIVE'
   and (a.user_id is null or m.joined_at < o.joined_at);
