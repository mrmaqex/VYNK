-- Removes the voice/video calling feature completely.
--
-- * vynk_sync is recreated without the "calls" and "call_signals" payloads, and it no longer
--   runs expire_stale_calls() (a write query) on every sync. Sync requests are now smaller and
--   cheaper for the Supabase free plan.
-- * The call RPCs, helper functions and both call tables (and all call rows) are dropped.
-- * Messaging, groups, statuses, contacts, blocks and media are not touched.
--
-- Safe to run more than once. Deploy together with app versionCode 5 (calling removed from the app).

create or replace function public.vynk_sync(p_since timestamptz default 'epoch')
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_uid uuid := auth.uid();
  v_now timestamptz := now();
  v_initial boolean := (p_since is null or p_since < timestamptz '1970-01-02 00:00:00+00');
  v_conversations jsonb;
  v_messages jsonb;
  v_receipts jsonb;
  v_typing jsonb;
  v_contacts jsonb;
  v_blocks jsonb;
begin
  if v_uid is null then
    raise exception 'not_authenticated' using errcode = '28000';
  end if;
  delete from public.typing_status t where t.updated_at < v_now - interval '30 seconds';

  select coalesce(jsonb_agg(x.j order by x.sort_ts desc), '[]'::jsonb) into v_conversations
  from (
    select c.updated_at as sort_ts,
      jsonb_build_object(
        'id', c.id,
        'type', c.type,
        'name', c.name,
        'description', c.description,
        'avatar_url', c.avatar_url,
        'created_by', c.created_by,
        'created_at', c.created_at,
        'updated_at', c.updated_at,
        'muted', cm.muted,
        'pinned', cm.pinned,
        'archived', cm.archived,
        'marked_unread', cm.marked_unread,
        'role', cm.role,
        'joined_at', cm.joined_at,
        'last_read_at', cm.last_read_at,
        'peer_id', (select o.user_id from public.conversation_members o where o.conversation_id = c.id and o.user_id <> v_uid limit 1),
        'members_count', (select count(*) from public.conversation_members o2 where o2.conversation_id = c.id),
        'unread_count', (
          select count(*) from public.messages um
          where um.conversation_id = c.id
            and um.sender_id <> v_uid
            and um.kind <> 'system'
            and um.deleted_at is null
            and um.created_at > greatest(coalesce(cm.last_read_at, cm.joined_at), cm.joined_at)
            and not vynk_private.is_blocked(v_uid, um.sender_id)
        ),
        'last_message', (
          select to_jsonb(lm) from (
            select m3.* from public.messages m3
            where m3.conversation_id = c.id
              and (m3.sender_id = v_uid or not vynk_private.is_blocked(v_uid, m3.sender_id))
            order by m3.created_at desc limit 1
          ) lm
        )
      ) as j
    from public.conversations c
    join public.conversation_members cm on cm.conversation_id = c.id and cm.user_id = v_uid
  ) x;

  if v_initial then
    select coalesce(jsonb_agg(to_jsonb(q) order by q.created_at asc), '[]'::jsonb) into v_messages
    from (
      select m.*
      from public.conversation_members cm
      join lateral (
        select mm.* from public.messages mm
        where mm.conversation_id = cm.conversation_id
          and (mm.sender_id = v_uid or not vynk_private.is_blocked(v_uid, mm.sender_id))
        order by mm.created_at desc
        limit 50
      ) m on true
      where cm.user_id = v_uid
    ) q;
  else
    select coalesce(jsonb_agg(to_jsonb(q) order by q.created_at asc), '[]'::jsonb) into v_messages
    from (
      select m.* from public.messages m
      where vynk_private.is_member(m.conversation_id, v_uid)
        and (m.sender_id = v_uid or not vynk_private.is_blocked(v_uid, m.sender_id))
        and (m.created_at > p_since - interval '2 seconds' or m.updated_at > p_since - interval '2 seconds')
      order by m.created_at asc
      limit 500
    ) q;
  end if;

  if v_initial then
    select coalesce(jsonb_agg(to_jsonb(r)), '[]'::jsonb) into v_receipts
    from (
      select mr.message_id, mr.user_id, mr.delivered_at, mr.read_at
      from public.message_receipts mr
      join public.messages m on m.id = mr.message_id
      where m.sender_id = v_uid
      limit 2000
    ) r;
  else
    select coalesce(jsonb_agg(to_jsonb(r)), '[]'::jsonb) into v_receipts
    from (
      select mr.message_id, mr.user_id, mr.delivered_at, mr.read_at
      from public.message_receipts mr
      join public.messages m on m.id = mr.message_id
      where m.sender_id = v_uid
        and (mr.delivered_at > p_since - interval '2 seconds' or mr.read_at > p_since - interval '2 seconds')
      limit 2000
    ) r;
  end if;

  select coalesce(jsonb_agg(jsonb_build_object('conversation_id', t.conversation_id, 'user_id', t.user_id)), '[]'::jsonb) into v_typing
  from public.typing_status t
  where t.user_id <> v_uid
    and t.updated_at > v_now - interval '6 seconds'
    and vynk_private.is_member(t.conversation_id, v_uid);

  select coalesce(jsonb_agg(jsonb_build_object('contact_id', c.contact_id, 'favorite', c.favorite)), '[]'::jsonb) into v_contacts
  from public.contacts c where c.owner_id = v_uid;

  select coalesce(jsonb_agg(jsonb_build_object('blocked_id', b.blocked_id)), '[]'::jsonb) into v_blocks
  from public.blocks b where b.blocker_id = v_uid;

  return jsonb_build_object(
    'server_time', v_now,
    'profile', (select to_jsonb(p) from public.profiles p where p.id = v_uid),
    'conversations', v_conversations,
    'messages', v_messages,
    'receipts', v_receipts,
    'typing', v_typing,
    'contacts', v_contacts,
    'blocks', v_blocks
  );
end;
$$;

-- ---------------------------------------------------------------------------
-- Remove the calling API and tables
-- ---------------------------------------------------------------------------
drop function if exists public.post_call_signal(uuid, text, jsonb);
drop function if exists public.end_call(uuid, text);
drop function if exists public.respond_call(uuid, boolean, jsonb);
drop function if exists public.start_call(uuid, text, jsonb);
drop function if exists vynk_private.expire_stale_calls();

drop table if exists public.call_signals;
drop table if exists public.calls;
drop function if exists vynk_private.is_call_participant(uuid, uuid);

-- Function privileges (same as before)
revoke all on function public.vynk_sync(timestamptz) from public, anon;
grant execute on function public.vynk_sync(timestamptz) to authenticated;

notify pgrst, 'reload schema';
