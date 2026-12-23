-- VYNK 0.1.0 - mutation RPCs
-- Android 2.2 - 4.3 HttpURLConnection does not support HTTP PATCH, so every mutation the app
-- performs goes through POST RPCs (or plain GET/POST/DELETE for tables and storage).

create or replace function public.update_my_profile(
  p_display_name text default null,
  p_bio text default null,
  p_avatar_url text default null,
  p_privacy_last_seen text default null,
  p_privacy_online text default null,
  p_privacy_profile text default null,
  p_privacy_read_receipts boolean default null
) returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_uid uuid := auth.uid();
  v_name text;
  v_row jsonb;
begin
  if v_uid is null then raise exception 'not_authenticated' using errcode = '28000'; end if;
  if p_display_name is not null then
    v_name := btrim(p_display_name);
    if char_length(v_name) < 1 or char_length(v_name) > 50 then
      raise exception 'invalid_display_name' using errcode = '22023';
    end if;
  end if;
  if p_bio is not null and char_length(p_bio) > 200 then
    raise exception 'bio_too_long' using errcode = '22023';
  end if;
  if p_privacy_last_seen is not null and p_privacy_last_seen not in ('everyone', 'contacts', 'nobody') then
    raise exception 'invalid_privacy' using errcode = '22023';
  end if;
  if p_privacy_online is not null and p_privacy_online not in ('everyone', 'contacts', 'nobody') then
    raise exception 'invalid_privacy' using errcode = '22023';
  end if;
  if p_privacy_profile is not null and p_privacy_profile not in ('everyone', 'contacts', 'nobody') then
    raise exception 'invalid_privacy' using errcode = '22023';
  end if;
  update public.profiles p
  set display_name = coalesce(v_name, p.display_name),
      bio = coalesce(p_bio, p.bio),
      avatar_url = case when p_avatar_url is null then p.avatar_url else nullif(btrim(p_avatar_url), '') end,
      privacy_last_seen = coalesce(p_privacy_last_seen, p.privacy_last_seen),
      privacy_online = coalesce(p_privacy_online, p.privacy_online),
      privacy_profile = coalesce(p_privacy_profile, p.privacy_profile),
      privacy_read_receipts = coalesce(p_privacy_read_receipts, p.privacy_read_receipts)
  where p.id = v_uid;
  select to_jsonb(p) into v_row from public.profiles p where p.id = v_uid;
  return v_row;
end;
$$;

create or replace function public.update_message(p_message uuid, p_body text default null, p_delete boolean default false)
returns jsonb language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_uid uuid := auth.uid();
  v_msg public.messages%rowtype;
begin
  if v_uid is null then raise exception 'not_authenticated' using errcode = '28000'; end if;
  select * into v_msg from public.messages m where m.id = p_message for update;
  if not found then raise exception 'not_found' using errcode = 'P0002'; end if;
  if v_msg.sender_id <> v_uid then raise exception 'forbidden' using errcode = '42501'; end if;
  if v_msg.kind = 'system' then raise exception 'system_message_immutable' using errcode = '42501'; end if;
  if v_msg.deleted_at is not null then raise exception 'message_deleted' using errcode = '42501'; end if;
  if coalesce(p_delete, false) then
    update public.messages m set deleted_at = now(), body = null where m.id = p_message returning * into v_msg;
  else
    if p_body is null or char_length(btrim(p_body)) < 1 then
      raise exception 'empty_message' using errcode = '22023';
    end if;
    if char_length(p_body) > 4000 then
      raise exception 'caption_too_long' using errcode = '22023';
    end if;
    update public.messages m set body = p_body, edited_at = now() where m.id = p_message returning * into v_msg;
  end if;
  return to_jsonb(v_msg);
end;
$$;

create or replace function public.set_conversation_flags(
  p_conversation uuid,
  p_muted boolean default null,
  p_pinned boolean default null,
  p_archived boolean default null,
  p_marked_unread boolean default null
) returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_uid uuid := auth.uid();
begin
  if v_uid is null then raise exception 'not_authenticated' using errcode = '28000'; end if;
  update public.conversation_members cm
  set muted = coalesce(p_muted, cm.muted),
      pinned = coalesce(p_pinned, cm.pinned),
      archived = coalesce(p_archived, cm.archived),
      marked_unread = coalesce(p_marked_unread, cm.marked_unread)
  where cm.conversation_id = p_conversation and cm.user_id = v_uid;
  if not found then
    raise exception 'not_a_member' using errcode = '42501';
  end if;
end;
$$;

create or replace function public.set_contact(p_contact uuid, p_add boolean default true, p_favorite boolean default null)
returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_uid uuid := auth.uid();
begin
  if v_uid is null then raise exception 'not_authenticated' using errcode = '28000'; end if;
  if p_contact is null or p_contact = v_uid then raise exception 'invalid_user' using errcode = '22023'; end if;
  if not exists (select 1 from public.profiles p where p.id = p_contact) then
    raise exception 'user_not_found' using errcode = 'P0002';
  end if;
  if coalesce(p_add, true) then
    if vynk_private.is_blocked(v_uid, p_contact) then raise exception 'blocked' using errcode = '42501'; end if;
    insert into public.contacts (owner_id, contact_id, favorite)
    values (v_uid, p_contact, coalesce(p_favorite, false))
    on conflict (owner_id, contact_id) do update
      set favorite = coalesce(p_favorite, public.contacts.favorite);
  else
    delete from public.contacts c where c.owner_id = v_uid and c.contact_id = p_contact;
  end if;
end;
$$;

create or replace function public.block_user(p_user uuid)
returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_uid uuid := auth.uid();
begin
  if v_uid is null then raise exception 'not_authenticated' using errcode = '28000'; end if;
  if p_user is null or p_user = v_uid then raise exception 'invalid_user' using errcode = '22023'; end if;
  if not exists (select 1 from public.profiles p where p.id = p_user) then
    raise exception 'user_not_found' using errcode = 'P0002';
  end if;
  insert into public.blocks (blocker_id, blocked_id) values (v_uid, p_user)
  on conflict (blocker_id, blocked_id) do nothing;
  delete from public.contacts c where c.owner_id = v_uid and c.contact_id = p_user;
end;
$$;

create or replace function public.unblock_user(p_user uuid)
returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_uid uuid := auth.uid();
begin
  if v_uid is null then raise exception 'not_authenticated' using errcode = '28000'; end if;
  delete from public.blocks b where b.blocker_id = v_uid and b.blocked_id = p_user;
end;
$$;

create or replace function public.delete_my_status(p_status uuid)
returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_uid uuid := auth.uid();
  v_id uuid;
begin
  if v_uid is null then raise exception 'not_authenticated' using errcode = '28000'; end if;
  delete from public.statuses s where s.id = p_status and s.user_id = v_uid returning s.id into v_id;
  if v_id is null then raise exception 'not_found' using errcode = 'P0002'; end if;
end;
$$;

create or replace function public.report_user(p_reported uuid, p_category text default 'other', p_details text default '')
returns uuid language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_uid uuid := auth.uid();
  v_id uuid;
begin
  if v_uid is null then raise exception 'not_authenticated' using errcode = '28000'; end if;
  if p_reported is null or p_reported = v_uid then raise exception 'invalid_user' using errcode = '22023'; end if;
  if not exists (select 1 from public.profiles p where p.id = p_reported) then
    raise exception 'user_not_found' using errcode = 'P0002';
  end if;
  if coalesce(p_category, 'other') not in ('spam', 'abuse', 'impersonation', 'harassment', 'other') then
    raise exception 'invalid_category' using errcode = '22023';
  end if;
  if char_length(coalesce(p_details, '')) > 1000 then
    raise exception 'details_too_long' using errcode = '22023';
  end if;
  insert into public.reports (reporter_id, reported_user_id, category, details)
  values (v_uid, p_reported, coalesce(p_category, 'other'), btrim(coalesce(p_details, '')))
  returning id into v_id;
  return v_id;
end;
$$;

revoke all on function public.update_my_profile(text, text, text, text, text, text, boolean) from public, anon, authenticated;
revoke all on function public.update_message(uuid, text, boolean) from public, anon, authenticated;
revoke all on function public.set_conversation_flags(uuid, boolean, boolean, boolean, boolean) from public, anon, authenticated;
revoke all on function public.set_contact(uuid, boolean, boolean) from public, anon, authenticated;
revoke all on function public.block_user(uuid) from public, anon, authenticated;
revoke all on function public.unblock_user(uuid) from public, anon, authenticated;
revoke all on function public.delete_my_status(uuid) from public, anon, authenticated;
revoke all on function public.report_user(uuid, text, text) from public, anon, authenticated;

grant execute on function public.update_my_profile(text, text, text, text, text, text, boolean) to authenticated;
grant execute on function public.update_message(uuid, text, boolean) to authenticated;
grant execute on function public.set_conversation_flags(uuid, boolean, boolean, boolean, boolean) to authenticated;
grant execute on function public.set_contact(uuid, boolean, boolean) to authenticated;
grant execute on function public.block_user(uuid) to authenticated;
grant execute on function public.unblock_user(uuid) to authenticated;
grant execute on function public.delete_my_status(uuid) to authenticated;
grant execute on function public.report_user(uuid, text, text) to authenticated;

notify pgrst, 'reload schema';
