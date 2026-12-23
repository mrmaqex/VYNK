-- VYNK 0.1.0 - RPC functions used by the Android client
-- Every function here is SECURITY DEFINER and validates the caller inside the database.
-- That means group admin rules, blocking, privacy and call state can not be bypassed by a modified app.

-- ---------------------------------------------------------------------------
-- Internal maintenance
-- ---------------------------------------------------------------------------
create or replace function vynk_private.expire_stale_calls()
returns void language sql security definer set search_path = public, pg_temp as $$
  update public.calls
  set status = 'missed', ended_at = now(), end_reason = 'no_answer', updated_at = now()
  where status = 'ringing' and created_at < now() - interval '45 seconds';
$$;
revoke all on function vynk_private.expire_stale_calls() from public, anon;
grant execute on function vynk_private.expire_stale_calls() to authenticated;

-- ---------------------------------------------------------------------------
-- Registration / account / presence
-- ---------------------------------------------------------------------------
create or replace function public.check_username_available(p_username text)
returns boolean language sql stable security definer set search_path = public, pg_temp as $$
  select p_username is not null
    and lower(btrim(p_username)) ~ '^[a-z0-9_]{3,20}$'
    and not exists (select 1 from public.profiles p where p.username = lower(btrim(p_username)));
$$;

create or replace function public.update_phone_hash(p_hash text)
returns void language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if auth.uid() is null then
    raise exception 'not_authenticated' using errcode = '28000';
  end if;
  if p_hash is not null and p_hash !~ '^[a-f0-9]{64}$' then
    raise exception 'invalid_phone_hash' using errcode = '22023';
  end if;
  update public.profiles set phone_hash = p_hash where id = auth.uid();
end;
$$;

create or replace function public.heartbeat(p_online boolean default true)
returns void language plpgsql security definer set search_path = public, pg_temp as $$
begin
  if auth.uid() is null then
    raise exception 'not_authenticated' using errcode = '28000';
  end if;
  update public.profiles
  set presence_state = case when coalesce(p_online, true) then 'online' else 'offline' end,
      last_seen_at = now()
  where id = auth.uid();
end;
$$;

-- ---------------------------------------------------------------------------
-- Conversations / groups
-- ---------------------------------------------------------------------------
create or replace function public.get_or_create_direct_conversation(p_other uuid)
returns uuid language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_uid uuid := auth.uid();
  v_key text;
  v_conv uuid;
begin
  if v_uid is null then
    raise exception 'not_authenticated' using errcode = '28000';
  end if;
  if p_other is null or p_other = v_uid then
    raise exception 'invalid_recipient' using errcode = '22023';
  end if;
  if not exists (select 1 from public.profiles p where p.id = p_other) then
    raise exception 'user_not_found' using errcode = 'P0002';
  end if;
  if vynk_private.is_blocked(v_uid, p_other) then
    raise exception 'blocked' using errcode = '42501';
  end if;
  v_key := least(v_uid::text, p_other::text) || ':' || greatest(v_uid::text, p_other::text);
  select c.id into v_conv from public.conversations c where c.direct_key = v_key;
  if v_conv is null then
    begin
      insert into public.conversations (type, direct_key, created_by)
      values ('direct', v_key, v_uid) returning id into v_conv;
      insert into public.conversation_members (conversation_id, user_id, role)
      values (v_conv, v_uid, 'member'), (v_conv, p_other, 'member');
    exception when unique_violation then
      select c.id into v_conv from public.conversations c where c.direct_key = v_key;
    end;
  end if;
  return v_conv;
end;
$$;

create or replace function public.create_group(p_name text, p_member_ids uuid[] default '{}'::uuid[], p_avatar_url text default null)
returns uuid language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_uid uuid := auth.uid();
  v_conv uuid;
  v_name text;
begin
  if v_uid is null then
    raise exception 'not_authenticated' using errcode = '28000';
  end if;
  v_name := btrim(coalesce(p_name, ''));
  if char_length(v_name) < 1 or char_length(v_name) > 60 then
    raise exception 'invalid_group_name' using errcode = '22023';
  end if;
  insert into public.conversations (type, name, avatar_url, created_by)
  values ('group', v_name, nullif(btrim(coalesce(p_avatar_url, '')), ''), v_uid)
  returning id into v_conv;
  insert into public.conversation_members (conversation_id, user_id, role)
  values (v_conv, v_uid, 'admin');
  if p_member_ids is not null then
    insert into public.conversation_members (conversation_id, user_id, role)
    select v_conv, p.id, 'member'
    from public.profiles p
    where p.id = any(p_member_ids)
      and p.id <> v_uid
      and not vynk_private.is_blocked(v_uid, p.id)
    order by p.username
    limit 100
    on conflict do nothing;
  end if;
  insert into public.messages (conversation_id, sender_id, client_uuid, kind, body)
  values (v_conv, v_uid, gen_random_uuid()::text, 'system', v_name || ' group created');
  return v_conv;
end;
$$;

create or replace function public.add_group_member(p_conversation uuid, p_user uuid)
returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_uid uuid := auth.uid();
  v_actor text;
  v_target text;
begin
  if v_uid is null then
    raise exception 'not_authenticated' using errcode = '28000';
  end if;
  if not vynk_private.is_group_admin(p_conversation, v_uid) then
    raise exception 'admin_required' using errcode = '42501';
  end if;
  if p_user is null or p_user = v_uid then
    raise exception 'invalid_user' using errcode = '22023';
  end if;
  select p.display_name into v_target from public.profiles p where p.id = p_user;
  if v_target is null then
    raise exception 'user_not_found' using errcode = 'P0002';
  end if;
  if vynk_private.is_blocked(v_uid, p_user) then
    raise exception 'blocked' using errcode = '42501';
  end if;
  if exists (select 1 from public.conversation_members cm where cm.conversation_id = p_conversation and cm.user_id = p_user) then
    return;
  end if;
  insert into public.conversation_members (conversation_id, user_id, role)
  values (p_conversation, p_user, 'member');
  select p.display_name into v_actor from public.profiles p where p.id = v_uid;
  insert into public.messages (conversation_id, sender_id, client_uuid, kind, body)
  values (p_conversation, v_uid, gen_random_uuid()::text, 'system', coalesce(v_actor, 'Admin') || ' added ' || v_target);
  update public.conversations set updated_at = now() where id = p_conversation;
end;
$$;

create or replace function public.remove_group_member(p_conversation uuid, p_user uuid)
returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_uid uuid := auth.uid();
  v_creator uuid;
  v_role text;
  v_actor text;
  v_target text;
begin
  if v_uid is null then
    raise exception 'not_authenticated' using errcode = '28000';
  end if;
  if not vynk_private.is_group_admin(p_conversation, v_uid) then
    raise exception 'admin_required' using errcode = '42501';
  end if;
  if p_user = v_uid then
    raise exception 'use_leave_group' using errcode = '22023';
  end if;
  select c.created_by into v_creator from public.conversations c where c.id = p_conversation;
  select cm.role into v_role from public.conversation_members cm where cm.conversation_id = p_conversation and cm.user_id = p_user;
  if v_role is null then
    raise exception 'member_not_found' using errcode = 'P0002';
  end if;
  if p_user = v_creator then
    raise exception 'cannot_remove_creator' using errcode = '42501';
  end if;
  if v_role = 'admin' and v_creator is distinct from v_uid then
    raise exception 'only_creator_can_remove_admin' using errcode = '42501';
  end if;
  select p.display_name into v_target from public.profiles p where p.id = p_user;
  select p.display_name into v_actor from public.profiles p where p.id = v_uid;
  delete from public.conversation_members cm where cm.conversation_id = p_conversation and cm.user_id = p_user;
  insert into public.messages (conversation_id, sender_id, client_uuid, kind, body)
  values (p_conversation, v_uid, gen_random_uuid()::text, 'system', coalesce(v_actor, 'Admin') || ' removed ' || coalesce(v_target, 'a member'));
  update public.conversations set updated_at = now() where id = p_conversation;
end;
$$;

create or replace function public.set_group_admin(p_conversation uuid, p_user uuid, p_is_admin boolean)
returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_uid uuid := auth.uid();
  v_creator uuid;
  v_role text;
  v_actor text;
  v_target text;
begin
  if v_uid is null then
    raise exception 'not_authenticated' using errcode = '28000';
  end if;
  if not vynk_private.is_group_admin(p_conversation, v_uid) then
    raise exception 'admin_required' using errcode = '42501';
  end if;
  select c.created_by into v_creator from public.conversations c where c.id = p_conversation;
  select cm.role into v_role from public.conversation_members cm where cm.conversation_id = p_conversation and cm.user_id = p_user;
  if v_role is null then
    raise exception 'member_not_found' using errcode = 'P0002';
  end if;
  if p_user = v_creator and not coalesce(p_is_admin, false) then
    raise exception 'cannot_demote_creator' using errcode = '42501';
  end if;
  if p_user = v_uid and not coalesce(p_is_admin, false) then
    raise exception 'cannot_demote_self' using errcode = '42501';
  end if;
  update public.conversation_members cm
  set role = case when coalesce(p_is_admin, false) then 'admin' else 'member' end
  where cm.conversation_id = p_conversation and cm.user_id = p_user;
  select p.display_name into v_target from public.profiles p where p.id = p_user;
  select p.display_name into v_actor from public.profiles p where p.id = v_uid;
  insert into public.messages (conversation_id, sender_id, client_uuid, kind, body)
  values (p_conversation, v_uid, gen_random_uuid()::text, 'system',
          coalesce(v_target, 'A member') || case when coalesce(p_is_admin, false) then ' is now an admin' else ' is no longer an admin' end);
  update public.conversations set updated_at = now() where id = p_conversation;
end;
$$;

create or replace function public.update_group_info(p_conversation uuid, p_name text default null, p_description text default null, p_avatar_url text default null)
returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_uid uuid := auth.uid();
  v_name text;
  v_desc text;
begin
  if v_uid is null then
    raise exception 'not_authenticated' using errcode = '28000';
  end if;
  if not vynk_private.is_group_admin(p_conversation, v_uid) then
    raise exception 'admin_required' using errcode = '42501';
  end if;
  if p_name is not null then
    v_name := btrim(p_name);
    if char_length(v_name) < 1 or char_length(v_name) > 60 then
      raise exception 'invalid_group_name' using errcode = '22023';
    end if;
  end if;
  if p_description is not null then
    v_desc := btrim(p_description);
    if char_length(v_desc) > 300 then
      raise exception 'description_too_long' using errcode = '22023';
    end if;
  end if;
  update public.conversations c
  set name = coalesce(v_name, c.name),
      description = coalesce(v_desc, c.description),
      avatar_url = case when p_avatar_url is null then c.avatar_url else nullif(btrim(p_avatar_url), '') end
  where c.id = p_conversation;
end;
$$;

create or replace function public.leave_group(p_conversation uuid)
returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_uid uuid := auth.uid();
  v_type text;
  v_role text;
  v_other uuid;
  v_actor text;
begin
  if v_uid is null then
    raise exception 'not_authenticated' using errcode = '28000';
  end if;
  if not vynk_private.is_member(p_conversation, v_uid) then
    raise exception 'not_a_member' using errcode = '42501';
  end if;
  select c.type into v_type from public.conversations c where c.id = p_conversation;
  if v_type is distinct from 'group' then
    raise exception 'not_a_group' using errcode = '22023';
  end if;
  select cm.role into v_role from public.conversation_members cm where cm.conversation_id = p_conversation and cm.user_id = v_uid;
  delete from public.conversation_members cm where cm.conversation_id = p_conversation and cm.user_id = v_uid;
  if v_role = 'admin' and not exists (
    select 1 from public.conversation_members cm where cm.conversation_id = p_conversation and cm.role = 'admin'
  ) then
    select cm.user_id into v_other
    from public.conversation_members cm
    where cm.conversation_id = p_conversation
    order by cm.joined_at asc, cm.user_id asc
    limit 1;
    if v_other is not null then
      update public.conversation_members cm set role = 'admin'
      where cm.conversation_id = p_conversation and cm.user_id = v_other;
    end if;
  end if;
  if exists (select 1 from public.conversation_members cm where cm.conversation_id = p_conversation) then
    select p.display_name into v_actor from public.profiles p where p.id = v_uid;
    insert into public.messages (conversation_id, sender_id, client_uuid, kind, body)
    values (p_conversation, v_uid, gen_random_uuid()::text, 'system', coalesce(v_actor, 'A member') || ' left');
    update public.conversations set updated_at = now() where id = p_conversation;
  else
    delete from public.conversations c where c.id = p_conversation;
  end if;
end;
$$;

create or replace function public.get_conversation_members(p_conversation uuid)
returns table (user_id uuid, role text, joined_at timestamptz, username text, display_name text, avatar_url text)
language plpgsql stable security definer set search_path = public, pg_temp as $$
begin
  if auth.uid() is null then
    raise exception 'not_authenticated' using errcode = '28000';
  end if;
  if not vynk_private.is_member(p_conversation, auth.uid()) then
    raise exception 'not_a_member' using errcode = '42501';
  end if;
  return query
    select cm.user_id, cm.role, cm.joined_at, pp.username, pp.display_name, pp.avatar_url
    from public.conversation_members cm
    left join public.public_profiles pp on pp.id = cm.user_id
    where cm.conversation_id = p_conversation
    order by case when cm.role = 'admin' then 0 else 1 end, cm.joined_at asc;
end;
$$;

-- ---------------------------------------------------------------------------
-- Discovery / profiles
-- ---------------------------------------------------------------------------
create or replace function public.search_users(p_query text, p_limit integer default 20, p_offset integer default 0)
returns table (id uuid, username text, display_name text, avatar_url text, bio text, is_online boolean, last_seen_at timestamptz, relation text)
language plpgsql stable security definer set search_path = public, pg_temp as $$
declare
  v_uid uuid := auth.uid();
  v_q text := lower(btrim(coalesce(p_query, '')));
begin
  if v_uid is null then
    raise exception 'not_authenticated' using errcode = '28000';
  end if;
  if char_length(v_q) < 1 then
    return;
  end if;
  v_q := left(v_q, 50);
  return query
    select pp.id, pp.username, pp.display_name, pp.avatar_url, pp.bio, pp.is_online, pp.last_seen_at,
           case when exists (
             select 1 from public.contacts c where c.owner_id = v_uid and c.contact_id = pp.id
           ) then 'contact' else 'none' end
    from public.public_profiles pp
    where pp.id <> v_uid
      and (pp.username like v_q || '%' or pp.display_name ilike '%' || v_q || '%')
    order by (pp.username = v_q) desc, (pp.username like v_q || '%') desc, pp.username asc
    limit greatest(1, least(coalesce(p_limit, 20), 50))
    offset greatest(0, coalesce(p_offset, 0));
end;
$$;

create or replace function public.discover_by_phone_hashes(p_hashes text[])
returns table (id uuid, username text, display_name text, avatar_url text, bio text, is_online boolean, last_seen_at timestamptz, relation text)
language plpgsql stable security definer set search_path = public, pg_temp as $$
declare
  v_uid uuid := auth.uid();
begin
  if v_uid is null then
    raise exception 'not_authenticated' using errcode = '28000';
  end if;
  if coalesce(array_length(p_hashes, 1), 0) = 0 or array_length(p_hashes, 1) > 3000 then
    return;
  end if;
  return query
    select pp.id, pp.username, pp.display_name, pp.avatar_url, pp.bio, pp.is_online, pp.last_seen_at,
           case when exists (
             select 1 from public.contacts c where c.owner_id = v_uid and c.contact_id = pp.id
           ) then 'contact' else 'none' end
    from public.public_profiles pp
    join public.profiles p on p.id = pp.id
    where pp.id <> v_uid
      and p.phone_hash = any(p_hashes)
    order by pp.username asc
    limit 200;
end;
$$;

create or replace function public.get_public_profile(p_user uuid)
returns jsonb language plpgsql stable security definer set search_path = public, pg_temp as $$
declare
  v_uid uuid := auth.uid();
  v_result jsonb;
begin
  if v_uid is null then
    raise exception 'not_authenticated' using errcode = '28000';
  end if;
  select jsonb_build_object(
    'id', pp.id,
    'username', pp.username,
    'display_name', pp.display_name,
    'avatar_url', pp.avatar_url,
    'bio', pp.bio,
    'created_at', pp.created_at,
    'is_online', pp.is_online,
    'last_seen_at', pp.last_seen_at,
    'is_self', pp.id = v_uid,
    'is_contact', exists (select 1 from public.contacts c where c.owner_id = v_uid and c.contact_id = pp.id),
    'is_favorite', exists (select 1 from public.contacts c where c.owner_id = v_uid and c.contact_id = pp.id and c.favorite),
    'can_message', pp.id <> v_uid and not vynk_private.is_blocked(v_uid, pp.id)
  ) into v_result
  from public.public_profiles pp
  where pp.id = p_user;
  if v_result is null then
    raise exception 'not_found' using errcode = 'P0002';
  end if;
  return v_result;
end;
$$;

create or replace function public.list_blocked_users()
returns table (user_id uuid, username text, display_name text, avatar_url text, blocked_at timestamptz)
language plpgsql stable security definer set search_path = public, pg_temp as $$
begin
  if auth.uid() is null then
    raise exception 'not_authenticated' using errcode = '28000';
  end if;
  return query
    select b.blocked_id, p.username, p.display_name, p.avatar_url, b.created_at
    from public.blocks b
    join public.profiles p on p.id = b.blocked_id
    where b.blocker_id = auth.uid()
    order by b.created_at desc;
end;
$$;

-- ---------------------------------------------------------------------------
-- Receipts
-- ---------------------------------------------------------------------------
create or replace function public.ack_conversation(p_conversation uuid, p_read boolean default true)
returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_uid uuid := auth.uid();
  v_show_read boolean;
begin
  if v_uid is null then
    raise exception 'not_authenticated' using errcode = '28000';
  end if;
  if not vynk_private.is_member(p_conversation, v_uid) then
    raise exception 'not_a_member' using errcode = '42501';
  end if;
  select p.privacy_read_receipts into v_show_read from public.profiles p where p.id = v_uid;
  insert into public.message_receipts (message_id, user_id, delivered_at, read_at)
  select m.id, v_uid, now(),
         case when coalesce(p_read, true) and coalesce(v_show_read, true) then now() else null end
  from public.messages m
  where m.conversation_id = p_conversation
    and m.sender_id <> v_uid
    and m.kind <> 'system'
    and not vynk_private.is_blocked(v_uid, m.sender_id)
  on conflict (message_id, user_id) do update
    set delivered_at = coalesce(public.message_receipts.delivered_at, excluded.delivered_at),
        read_at = case when excluded.read_at is not null
                       then coalesce(public.message_receipts.read_at, excluded.read_at)
                       else public.message_receipts.read_at end;
  if coalesce(p_read, true) then
    update public.conversation_members cm
    set last_read_at = now(), marked_unread = false
    where cm.conversation_id = p_conversation and cm.user_id = v_uid;
  end if;
end;
$$;

-- ---------------------------------------------------------------------------
-- Status
-- ---------------------------------------------------------------------------
create or replace function public.create_status(
  p_kind text,
  p_body text default null,
  p_caption text default null,
  p_media_path text default null,
  p_media_mime text default null,
  p_thumb_path text default null,
  p_background text default '#176BFF',
  p_privacy text default 'contacts',
  p_audience uuid[] default '{}'::uuid[]
) returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_uid uuid := auth.uid();
  v_id uuid;
  v_audience uuid[];
  v_row jsonb;
  v_bg text;
begin
  if v_uid is null then
    raise exception 'not_authenticated' using errcode = '28000';
  end if;
  if p_kind is null or p_kind not in ('text', 'image', 'video') then
    raise exception 'invalid_kind' using errcode = '22023';
  end if;
  if p_privacy is null or p_privacy not in ('contacts', 'selected', 'excluded') then
    raise exception 'invalid_privacy' using errcode = '22023';
  end if;
  if p_privacy = 'selected' and coalesce(array_length(p_audience, 1), 0) = 0 then
    raise exception 'audience_required' using errcode = '22023';
  end if;
  if p_audience is not null then
    select coalesce(array_agg(distinct c.contact_id), '{}'::uuid[]) into v_audience
    from public.contacts c
    where c.owner_id = v_uid and c.contact_id = any(p_audience);
  else
    v_audience := '{}'::uuid[];
  end if;
  if p_privacy = 'selected' and coalesce(array_length(v_audience, 1), 0) = 0 then
    raise exception 'invalid_audience' using errcode = '22023';
  end if;
  v_bg := case when p_background ~ '^#[0-9A-Fa-f]{6}$' then upper(p_background) else '#176BFF' end;
  insert into public.statuses (user_id, kind, body, caption, background, media_path, media_mime, thumb_path, privacy)
  values (
    v_uid, p_kind,
    case when p_kind = 'text' then btrim(coalesce(p_body, '')) else null end,
    case when p_kind = 'text' then null else nullif(btrim(coalesce(p_caption, '')), '') end,
    v_bg,
    case when p_kind = 'text' then null else p_media_path end,
    case when p_kind = 'text' then null else p_media_mime end,
    case when p_kind = 'text' then null else nullif(btrim(coalesce(p_thumb_path, '')), '') end,
    p_privacy
  ) returning id into v_id;
  if p_privacy in ('selected', 'excluded') and coalesce(array_length(v_audience, 1), 0) > 0 then
    insert into public.status_audience (status_id, user_id)
    select v_id, a from unnest(v_audience) as a
    on conflict do nothing;
  end if;
  select to_jsonb(s) into v_row from public.statuses s where s.id = v_id;
  return v_row;
end;
$$;

create or replace function public.view_status(p_status uuid)
returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_uid uuid := auth.uid();
begin
  if v_uid is null then
    raise exception 'not_authenticated' using errcode = '28000';
  end if;
  if not vynk_private.can_view_status(p_status, v_uid) then
    raise exception 'forbidden' using errcode = '42501';
  end if;
  if exists (select 1 from public.statuses s where s.id = p_status and s.user_id = v_uid) then
    return;
  end if;
  insert into public.status_views (status_id, viewer_id) values (p_status, v_uid)
  on conflict do nothing;
end;
$$;

-- ---------------------------------------------------------------------------
-- Calls (signaling state machine; media goes through the Vynk gateway)
-- ---------------------------------------------------------------------------
create or replace function public.start_call(p_callee uuid, p_kind text default 'voice', p_relay jsonb default null)
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_uid uuid := auth.uid();
  v_call public.calls%rowtype;
begin
  if v_uid is null then
    raise exception 'not_authenticated' using errcode = '28000';
  end if;
  if p_kind is null or p_kind not in ('voice', 'video') then
    raise exception 'invalid_kind' using errcode = '22023';
  end if;
  if p_callee is null or p_callee = v_uid then
    raise exception 'invalid_recipient' using errcode = '22023';
  end if;
  if not exists (select 1 from public.profiles p where p.id = p_callee) then
    raise exception 'user_not_found' using errcode = 'P0002';
  end if;
  if vynk_private.is_blocked(v_uid, p_callee) then
    raise exception 'blocked' using errcode = '42501';
  end if;
  if p_relay is not null and pg_column_size(p_relay) > 8000 then
    raise exception 'payload_too_large' using errcode = '22023';
  end if;
  perform vynk_private.expire_stale_calls();
  if exists (
    select 1 from public.calls c
    where c.status in ('ringing', 'accepted') and (c.caller_id = v_uid or c.callee_id = v_uid)
  ) then
    raise exception 'you_are_busy' using errcode = 'P0001';
  end if;
  if exists (
    select 1 from public.calls c
    where c.status in ('ringing', 'accepted') and (c.caller_id = p_callee or c.callee_id = p_callee)
  ) then
    raise exception 'callee_busy' using errcode = 'P0001';
  end if;
  insert into public.calls (caller_id, callee_id, kind, relay)
  values (v_uid, p_callee, p_kind, p_relay)
  returning * into v_call;
  return to_jsonb(v_call);
end;
$$;

create or replace function public.respond_call(p_call uuid, p_accept boolean, p_relay jsonb default null)
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_uid uuid := auth.uid();
  v_call public.calls%rowtype;
begin
  if v_uid is null then
    raise exception 'not_authenticated' using errcode = '28000';
  end if;
  if p_relay is not null and pg_column_size(p_relay) > 8000 then
    raise exception 'payload_too_large' using errcode = '22023';
  end if;
  perform vynk_private.expire_stale_calls();
  select * into v_call from public.calls c where c.id = p_call for update;
  if not found then
    raise exception 'call_not_found' using errcode = 'P0002';
  end if;
  if v_call.callee_id <> v_uid then
    raise exception 'forbidden' using errcode = '42501';
  end if;
  if v_call.status <> 'ringing' then
    raise exception 'call_not_ringing' using errcode = 'P0001';
  end if;
  if coalesce(p_accept, false) then
    update public.calls c
    set status = 'accepted', answered_at = now(), relay = coalesce(p_relay, c.relay)
    where c.id = p_call returning * into v_call;
  else
    update public.calls c
    set status = 'declined', ended_at = now(), end_reason = 'declined'
    where c.id = p_call returning * into v_call;
  end if;
  return to_jsonb(v_call);
end;
$$;

create or replace function public.end_call(p_call uuid, p_reason text default 'hangup')
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_uid uuid := auth.uid();
  v_call public.calls%rowtype;
begin
  if v_uid is null then
    raise exception 'not_authenticated' using errcode = '28000';
  end if;
  select * into v_call from public.calls c where c.id = p_call for update;
  if not found then
    raise exception 'call_not_found' using errcode = 'P0002';
  end if;
  if v_uid <> v_call.caller_id and v_uid <> v_call.callee_id then
    raise exception 'forbidden' using errcode = '42501';
  end if;
  if v_call.status = 'ringing' then
    update public.calls c
    set status = case when v_uid = v_call.caller_id then 'cancelled' else 'declined' end,
        ended_at = now(),
        end_reason = left(coalesce(p_reason, 'hangup'), 40)
    where c.id = p_call returning * into v_call;
  elsif v_call.status = 'accepted' then
    update public.calls c
    set status = 'ended', ended_at = now(), end_reason = left(coalesce(p_reason, 'hangup'), 40)
    where c.id = p_call returning * into v_call;
  end if;
  return to_jsonb(v_call);
end;
$$;

create or replace function public.post_call_signal(p_call uuid, p_kind text, p_payload jsonb default '{}'::jsonb)
returns bigint language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_uid uuid := auth.uid();
  v_call public.calls%rowtype;
  v_id bigint;
begin
  if v_uid is null then
    raise exception 'not_authenticated' using errcode = '28000';
  end if;
  select * into v_call from public.calls c where c.id = p_call;
  if not found then
    raise exception 'call_not_found' using errcode = 'P0002';
  end if;
  if v_uid <> v_call.caller_id and v_uid <> v_call.callee_id then
    raise exception 'forbidden' using errcode = '42501';
  end if;
  if v_call.status not in ('ringing', 'accepted') then
    raise exception 'call_ended' using errcode = 'P0001';
  end if;
  if p_kind is null or char_length(p_kind) < 1 or char_length(p_kind) > 40 then
    raise exception 'invalid_kind' using errcode = '22023';
  end if;
  if pg_column_size(coalesce(p_payload, '{}'::jsonb)) > 8000 then
    raise exception 'payload_too_large' using errcode = '22023';
  end if;
  insert into public.call_signals (call_id, sender_id, kind, payload)
  values (p_call, v_uid, p_kind, coalesce(p_payload, '{}'::jsonb))
  returning id into v_id;
  return v_id;
end;
$$;

-- ---------------------------------------------------------------------------
-- Sync: one lightweight request returns everything that changed
-- ---------------------------------------------------------------------------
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
  v_calls jsonb;
  v_signals jsonb;
  v_contacts jsonb;
  v_blocks jsonb;
begin
  if v_uid is null then
    raise exception 'not_authenticated' using errcode = '28000';
  end if;
  perform vynk_private.expire_stale_calls();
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

  select coalesce(jsonb_agg(to_jsonb(c)), '[]'::jsonb) into v_calls
  from (
    select * from public.calls c
    where (c.caller_id = v_uid or c.callee_id = v_uid)
      and (c.status in ('ringing', 'accepted') or c.updated_at > p_since - interval '2 seconds')
    order by c.created_at desc
    limit 30
  ) c;

  if v_initial then
    select coalesce(jsonb_agg(to_jsonb(s) order by s.created_at asc), '[]'::jsonb) into v_signals
    from (
      select cs.* from public.call_signals cs
      join public.calls c on c.id = cs.call_id
      where (c.caller_id = v_uid or c.callee_id = v_uid)
        and c.status in ('ringing', 'accepted')
      order by cs.created_at desc
      limit 100
    ) s;
  else
    select coalesce(jsonb_agg(to_jsonb(s) order by s.created_at asc), '[]'::jsonb) into v_signals
    from (
      select cs.* from public.call_signals cs
      where cs.created_at > p_since - interval '2 seconds'
        and vynk_private.is_call_participant(cs.call_id, v_uid)
      order by cs.created_at asc
      limit 200
    ) s;
  end if;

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
    'calls', v_calls,
    'call_signals', v_signals,
    'contacts', v_contacts,
    'blocks', v_blocks
  );
end;
$$;

-- ---------------------------------------------------------------------------
-- Function privileges
-- ---------------------------------------------------------------------------
revoke all on all functions in schema public from public, anon, authenticated;

grant execute on function public.check_username_available(text) to anon, authenticated;
grant execute on function public.update_phone_hash(text) to authenticated;
grant execute on function public.heartbeat(boolean) to authenticated;
grant execute on function public.get_or_create_direct_conversation(uuid) to authenticated;
grant execute on function public.create_group(text, uuid[], text) to authenticated;
grant execute on function public.add_group_member(uuid, uuid) to authenticated;
grant execute on function public.remove_group_member(uuid, uuid) to authenticated;
grant execute on function public.set_group_admin(uuid, uuid, boolean) to authenticated;
grant execute on function public.update_group_info(uuid, text, text, text) to authenticated;
grant execute on function public.leave_group(uuid) to authenticated;
grant execute on function public.get_conversation_members(uuid) to authenticated;
grant execute on function public.search_users(text, integer, integer) to authenticated;
grant execute on function public.discover_by_phone_hashes(text[]) to authenticated;
grant execute on function public.get_public_profile(uuid) to authenticated;
grant execute on function public.list_blocked_users() to authenticated;
grant execute on function public.ack_conversation(uuid, boolean) to authenticated;
grant execute on function public.create_status(text, text, text, text, text, text, text, text, uuid[]) to authenticated;
grant execute on function public.view_status(uuid) to authenticated;
grant execute on function public.start_call(uuid, text, jsonb) to authenticated;
grant execute on function public.respond_call(uuid, boolean, jsonb) to authenticated;
grant execute on function public.end_call(uuid, text) to authenticated;
grant execute on function public.post_call_signal(uuid, text, jsonb) to authenticated;
grant execute on function public.vynk_sync(timestamptz) to authenticated;

-- The auth trigger must stay executable by the auth service
grant execute on function public.handle_new_user() to supabase_auth_admin;

notify pgrst, 'reload schema';
