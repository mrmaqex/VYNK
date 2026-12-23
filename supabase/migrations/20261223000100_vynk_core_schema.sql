-- VYNK 0.1.0 - core schema, helper functions, views and triggers
-- Target: Supabase PostgreSQL 15+
-- All private tables are protected by Row Level Security (see 20261223000200_vynk_rls.sql).

create extension if not exists pgcrypto;

create schema if not exists vynk_private;
revoke all on schema vynk_private from public;
grant usage on schema vynk_private to authenticated;

-- ---------------------------------------------------------------------------
-- Tables
-- ---------------------------------------------------------------------------

create table if not exists public.profiles (
  id uuid primary key references auth.users(id) on delete cascade,
  username text not null unique,
  display_name text not null,
  bio text not null default '',
  avatar_url text,
  phone_hash text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  presence_state text not null default 'offline' check (presence_state in ('online', 'offline')),
  last_seen_at timestamptz not null default now(),
  privacy_last_seen text not null default 'contacts' check (privacy_last_seen in ('everyone', 'contacts', 'nobody')),
  privacy_online text not null default 'contacts' check (privacy_online in ('everyone', 'contacts', 'nobody')),
  privacy_profile text not null default 'everyone' check (privacy_profile in ('everyone', 'contacts', 'nobody')),
  privacy_read_receipts boolean not null default true,
  is_moderator boolean not null default false,
  constraint profiles_username_format check (username = lower(username) and username ~ '^[a-z0-9_]{3,20}$'),
  constraint profiles_display_name_len check (char_length(display_name) between 1 and 50),
  constraint profiles_bio_len check (char_length(bio) <= 200),
  constraint profiles_phone_hash_format check (phone_hash is null or phone_hash ~ '^[a-f0-9]{64}$')
);
create index if not exists profiles_username_idx on public.profiles (username);
create index if not exists profiles_phone_hash_idx on public.profiles (phone_hash) where phone_hash is not null;

create table if not exists public.contacts (
  owner_id uuid not null references public.profiles(id) on delete cascade,
  contact_id uuid not null references public.profiles(id) on delete cascade,
  favorite boolean not null default false,
  created_at timestamptz not null default now(),
  primary key (owner_id, contact_id),
  constraint contacts_not_self check (owner_id <> contact_id)
);
create index if not exists contacts_contact_idx on public.contacts (contact_id);

create table if not exists public.blocks (
  blocker_id uuid not null references public.profiles(id) on delete cascade,
  blocked_id uuid not null references public.profiles(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (blocker_id, blocked_id),
  constraint blocks_not_self check (blocker_id <> blocked_id)
);
create index if not exists blocks_blocked_idx on public.blocks (blocked_id);

create table if not exists public.conversations (
  id uuid primary key default gen_random_uuid(),
  type text not null check (type in ('direct', 'group')),
  direct_key text unique,
  name text,
  description text not null default '',
  avatar_url text,
  created_by uuid references public.profiles(id) on delete set null,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  constraint conversations_direct_fields check (type = 'group' or (name is null and direct_key is not null)),
  constraint conversations_group_fields check (type = 'direct' or direct_key is null),
  constraint conversations_name_len check (name is null or char_length(name) between 1 and 60),
  constraint conversations_desc_len check (char_length(description) <= 300)
);

create table if not exists public.conversation_members (
  conversation_id uuid not null references public.conversations(id) on delete cascade,
  user_id uuid not null references public.profiles(id) on delete cascade,
  role text not null default 'member' check (role in ('member', 'admin')),
  joined_at timestamptz not null default now(),
  last_read_at timestamptz,
  muted boolean not null default false,
  pinned boolean not null default false,
  archived boolean not null default false,
  marked_unread boolean not null default false,
  primary key (conversation_id, user_id)
);
create index if not exists conversation_members_user_idx on public.conversation_members (user_id);

create table if not exists public.messages (
  id uuid primary key default gen_random_uuid(),
  conversation_id uuid not null references public.conversations(id) on delete cascade,
  sender_id uuid not null references public.profiles(id) on delete cascade,
  client_uuid text not null,
  kind text not null default 'text' check (kind in ('text', 'image', 'video', 'voice', 'audio', 'file', 'system')),
  body text,
  reply_to_id uuid references public.messages(id) on delete set null,
  media_path text,
  media_mime text,
  media_size bigint,
  media_name text,
  media_duration_ms integer,
  media_width integer,
  media_height integer,
  thumb_path text,
  edited_at timestamptz,
  deleted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (sender_id, client_uuid),
  constraint messages_body_len check (body is null or char_length(body) <= 4000),
  constraint messages_media_size check (media_size is null or media_size between 0 and 52428800),
  constraint messages_duration check (media_duration_ms is null or media_duration_ms between 0 and 3600000)
);
create index if not exists messages_conversation_created_idx on public.messages (conversation_id, created_at desc);
create index if not exists messages_conversation_updated_idx on public.messages (conversation_id, updated_at);
create index if not exists messages_sender_idx on public.messages (sender_id);

create table if not exists public.message_receipts (
  message_id uuid not null references public.messages(id) on delete cascade,
  user_id uuid not null references public.profiles(id) on delete cascade,
  delivered_at timestamptz,
  read_at timestamptz,
  primary key (message_id, user_id)
);
create index if not exists message_receipts_user_idx on public.message_receipts (user_id);

create table if not exists public.typing_status (
  conversation_id uuid not null references public.conversations(id) on delete cascade,
  user_id uuid not null references public.profiles(id) on delete cascade,
  updated_at timestamptz not null default now(),
  primary key (conversation_id, user_id)
);

create table if not exists public.statuses (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references public.profiles(id) on delete cascade,
  kind text not null check (kind in ('text', 'image', 'video')),
  body text,
  caption text,
  background text not null default '#176BFF',
  media_path text,
  media_mime text,
  thumb_path text,
  privacy text not null default 'contacts' check (privacy in ('contacts', 'selected', 'excluded')),
  created_at timestamptz not null default now(),
  expires_at timestamptz not null default (now() + interval '24 hours'),
  constraint statuses_body_len check (body is null or char_length(body) <= 700),
  constraint statuses_caption_len check (caption is null or char_length(caption) <= 300)
);
create index if not exists statuses_user_idx on public.statuses (user_id, created_at desc);
create index if not exists statuses_expires_idx on public.statuses (expires_at);

create table if not exists public.status_audience (
  status_id uuid not null references public.statuses(id) on delete cascade,
  user_id uuid not null references public.profiles(id) on delete cascade,
  primary key (status_id, user_id)
);

create table if not exists public.status_views (
  status_id uuid not null references public.statuses(id) on delete cascade,
  viewer_id uuid not null references public.profiles(id) on delete cascade,
  viewed_at timestamptz not null default now(),
  primary key (status_id, viewer_id)
);

create table if not exists public.calls (
  id uuid primary key default gen_random_uuid(),
  caller_id uuid not null references public.profiles(id) on delete cascade,
  callee_id uuid not null references public.profiles(id) on delete cascade,
  kind text not null default 'voice' check (kind in ('voice', 'video')),
  status text not null default 'ringing' check (status in ('ringing', 'accepted', 'declined', 'ended', 'missed', 'cancelled', 'failed')),
  relay jsonb,
  created_at timestamptz not null default now(),
  answered_at timestamptz,
  ended_at timestamptz,
  end_reason text,
  updated_at timestamptz not null default now(),
  constraint calls_no_self check (caller_id <> callee_id)
);
create index if not exists calls_caller_idx on public.calls (caller_id, created_at desc);
create index if not exists calls_callee_idx on public.calls (callee_id, created_at desc);

create table if not exists public.call_signals (
  id bigserial primary key,
  call_id uuid not null references public.calls(id) on delete cascade,
  sender_id uuid not null references public.profiles(id) on delete cascade,
  kind text not null,
  payload jsonb not null default '{}'::jsonb,
  created_at timestamptz not null default now()
);
create index if not exists call_signals_call_idx on public.call_signals (call_id, id);

create table if not exists public.reports (
  id uuid primary key default gen_random_uuid(),
  reporter_id uuid not null references public.profiles(id) on delete cascade,
  reported_user_id uuid not null references public.profiles(id) on delete cascade,
  category text not null default 'other' check (category in ('spam', 'abuse', 'impersonation', 'harassment', 'other')),
  details text not null default '',
  status text not null default 'open' check (status in ('open', 'reviewing', 'resolved', 'dismissed')),
  created_at timestamptz not null default now(),
  resolved_at timestamptz,
  resolution_note text,
  constraint reports_not_self check (reporter_id <> reported_user_id),
  constraint reports_details_len check (char_length(details) <= 1000)
);
create index if not exists reports_reporter_idx on public.reports (reporter_id, created_at desc);
create index if not exists reports_status_idx on public.reports (status, created_at);

-- ---------------------------------------------------------------------------
-- Private helper functions (not exposed through PostgREST)
-- ---------------------------------------------------------------------------

create or replace function vynk_private.is_blocked(p_a uuid, p_b uuid)
returns boolean language sql stable security definer set search_path = public, pg_temp as $$
  select p_a is not null and p_b is not null and exists (
    select 1 from public.blocks b
    where (b.blocker_id = p_a and b.blocked_id = p_b)
       or (b.blocker_id = p_b and b.blocked_id = p_a)
  );
$$;

create or replace function vynk_private.is_contact(p_a uuid, p_b uuid)
returns boolean language sql stable security definer set search_path = public, pg_temp as $$
  select p_a is not null and p_b is not null and exists (
    select 1 from public.contacts c
    where (c.owner_id = p_a and c.contact_id = p_b)
       or (c.owner_id = p_b and c.contact_id = p_a)
  );
$$;

create or replace function vynk_private.is_member(p_conv uuid, p_uid uuid)
returns boolean language sql stable security definer set search_path = public, pg_temp as $$
  select exists (
    select 1 from public.conversation_members cm
    where cm.conversation_id = p_conv and cm.user_id = p_uid
  );
$$;

create or replace function vynk_private.is_group_admin(p_conv uuid, p_uid uuid)
returns boolean language sql stable security definer set search_path = public, pg_temp as $$
  select exists (
    select 1 from public.conversation_members cm
    join public.conversations c on c.id = cm.conversation_id
    where cm.conversation_id = p_conv and cm.user_id = p_uid and cm.role = 'admin' and c.type = 'group'
  );
$$;

create or replace function vynk_private.is_group_path_admin(p_name text, p_uid uuid)
returns boolean language plpgsql stable security definer set search_path = public, pg_temp as $$
declare
  v text;
begin
  if p_uid is null or split_part(p_name, '/', 1) <> 'groups' then
    return false;
  end if;
  v := split_part(p_name, '/', 2);
  if v !~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' then
    return false;
  end if;
  return vynk_private.is_group_admin(v::uuid, p_uid);
end;
$$;

create or replace function vynk_private.is_call_participant(p_call uuid, p_uid uuid)
returns boolean language sql stable security definer set search_path = public, pg_temp as $$
  select exists (
    select 1 from public.calls c
    where c.id = p_call and (c.caller_id = p_uid or c.callee_id = p_uid)
  );
$$;

create or replace function vynk_private.is_moderator(p_uid uuid)
returns boolean language sql stable security definer set search_path = public, pg_temp as $$
  select coalesce((select p.is_moderator from public.profiles p where p.id = p_uid), false);
$$;

create or replace function vynk_private.effective_online(p_uid uuid)
returns boolean language sql stable security definer set search_path = public, pg_temp as $$
  select coalesce((
    select p.presence_state = 'online' and p.last_seen_at > now() - interval '45 seconds'
    from public.profiles p where p.id = p_uid
  ), false);
$$;

create or replace function vynk_private.can_view_profile_field(p_owner uuid, p_privacy text)
returns boolean language plpgsql stable security definer set search_path = public, pg_temp as $$
declare
  v_viewer uuid := auth.uid();
begin
  if v_viewer is null then
    return false;
  end if;
  if p_owner = v_viewer or p_privacy = 'everyone' then
    return true;
  end if;
  if p_privacy = 'contacts' then
    return vynk_private.is_contact(p_owner, v_viewer);
  end if;
  return false;
end;
$$;

create or replace function vynk_private.can_send_to_conversation(p_conv uuid, p_uid uuid)
returns boolean language sql stable security definer set search_path = public, pg_temp as $$
  select exists (
    select 1
    from public.conversations c
    join public.conversation_members cm on cm.conversation_id = c.id and cm.user_id = p_uid
    where c.id = p_conv
      and (
        c.type = 'group'
        or not exists (
          select 1 from public.conversation_members o
          where o.conversation_id = c.id
            and o.user_id <> p_uid
            and vynk_private.is_blocked(p_uid, o.user_id)
        )
      )
  );
$$;

create or replace function vynk_private.can_view_status(p_status uuid, p_viewer uuid)
returns boolean language sql stable security definer set search_path = public, pg_temp as $$
  select exists (
    select 1 from public.statuses s
    where s.id = p_status
      and s.expires_at > now()
      and p_viewer is not null
      and (
        s.user_id = p_viewer
        or (
          not vynk_private.is_blocked(s.user_id, p_viewer)
          and (
            (s.privacy = 'contacts' and vynk_private.is_contact(s.user_id, p_viewer))
            or (s.privacy = 'selected' and exists (
              select 1 from public.status_audience a where a.status_id = s.id and a.user_id = p_viewer))
            or (s.privacy = 'excluded' and vynk_private.is_contact(s.user_id, p_viewer)
                and not exists (select 1 from public.status_audience a where a.status_id = s.id and a.user_id = p_viewer))
          )
        )
      )
  );
$$;

create or replace function vynk_private.can_view_status_path(p_name text, p_viewer uuid)
returns boolean language sql stable security definer set search_path = public, pg_temp as $$
  select exists (
    select 1 from public.statuses s
    where s.media_path = p_name and vynk_private.can_view_status(s.id, p_viewer)
  );
$$;

create or replace function vynk_private.can_access_media_path(p_name text, p_uid uuid)
returns boolean language plpgsql stable security definer set search_path = public, pg_temp as $$
declare
  v text;
begin
  if p_uid is null then
    return false;
  end if;
  v := split_part(p_name, '/', 1);
  if v !~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' then
    return false;
  end if;
  return vynk_private.is_member(v::uuid, p_uid);
end;
$$;

create or replace function vynk_private.reply_in_conversation(p_msg uuid, p_conv uuid)
returns boolean language sql stable security definer set search_path = public, pg_temp as $$
  select exists (select 1 from public.messages m where m.id = p_msg and m.conversation_id = p_conv);
$$;

create or replace function vynk_private.can_see_message(p_msg uuid, p_uid uuid)
returns boolean language sql stable security definer set search_path = public, pg_temp as $$
  select exists (
    select 1 from public.messages m
    where m.id = p_msg
      and vynk_private.is_member(m.conversation_id, p_uid)
      and (m.sender_id = p_uid or not vynk_private.is_blocked(p_uid, m.sender_id))
  );
$$;

-- ---------------------------------------------------------------------------
-- Public read-only view with privacy rules applied
-- ---------------------------------------------------------------------------

create or replace view public.public_profiles
with (security_barrier = true) as
select
  p.id,
  p.username,
  p.display_name,
  p.avatar_url,
  case when vynk_private.can_view_profile_field(p.id, p.privacy_profile) then p.bio else null end as bio,
  case when vynk_private.can_view_profile_field(p.id, p.privacy_profile) then p.created_at else null end as created_at,
  case when vynk_private.can_view_profile_field(p.id, p.privacy_online) then vynk_private.effective_online(p.id) else null end as is_online,
  case when vynk_private.can_view_profile_field(p.id, p.privacy_last_seen) then p.last_seen_at else null end as last_seen_at
from public.profiles p
where auth.uid() is not null
  and not vynk_private.is_blocked(auth.uid(), p.id);

-- ---------------------------------------------------------------------------
-- Trigger functions
-- ---------------------------------------------------------------------------

create or replace function vynk_private.set_updated_at()
returns trigger language plpgsql as $$
begin
  new.updated_at := now();
  return new;
end;
$$;

create or replace function vynk_private.touch_conversation()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
begin
  update public.conversations set updated_at = now() where id = new.conversation_id;
  return new;
end;
$$;

create or replace function public.handle_new_user()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
declare
  v_username text;
  v_display text;
begin
  v_username := lower(trim(coalesce(new.raw_user_meta_data->>'username', '')));
  if v_username !~ '^[a-z0-9_]{3,20}$' then
    raise exception 'invalid_username' using errcode = '22023';
  end if;
  if exists (select 1 from public.profiles where username = v_username) then
    raise exception 'username_taken' using errcode = '23505';
  end if;
  v_display := left(trim(coalesce(new.raw_user_meta_data->>'display_name', '')), 50);
  if char_length(v_display) < 1 then
    v_display := v_username;
  end if;
  insert into public.profiles (id, username, display_name, avatar_url)
  values (new.id, v_username, v_display, nullif(trim(coalesce(new.raw_user_meta_data->>'avatar_url', '')), ''));
  return new;
end;
$$;

create or replace function vynk_private.guard_profile_update()
returns trigger language plpgsql as $$
begin
  if current_user in ('authenticated', 'anon') then
    new.id := old.id;
    new.username := old.username;
    new.created_at := old.created_at;
    new.phone_hash := old.phone_hash;
    new.is_moderator := old.is_moderator;
    new.presence_state := old.presence_state;
    new.last_seen_at := old.last_seen_at;
  end if;
  new.display_name := left(trim(new.display_name), 50);
  new.bio := left(coalesce(new.bio, ''), 200);
  return new;
end;
$$;

create or replace function vynk_private.guard_member_update()
returns trigger language plpgsql as $$
begin
  if current_user in ('authenticated', 'anon') then
    new.conversation_id := old.conversation_id;
    new.user_id := old.user_id;
    new.role := old.role;
    new.joined_at := old.joined_at;
    new.last_read_at := old.last_read_at;
  end if;
  return new;
end;
$$;

create or replace function vynk_private.guard_message_insert()
returns trigger language plpgsql security definer set search_path = public, pg_temp as $$
begin
  new.created_at := now();
  new.updated_at := new.created_at;
  new.edited_at := null;
  if new.kind = 'system' then
    if new.body is null or char_length(trim(new.body)) < 1 then
      raise exception 'invalid_message' using errcode = '22023';
    end if;
  elsif new.kind = 'text' then
    if new.body is null or char_length(trim(new.body)) < 1 then
      raise exception 'empty_message' using errcode = '22023';
    end if;
    new.media_path := null;
    new.media_mime := null;
    new.media_size := null;
    new.media_name := null;
    new.thumb_path := null;
  else
    if new.media_path is null then
      raise exception 'media_required' using errcode = '22023';
    end if;
  end if;
  if new.kind <> 'text' and new.kind <> 'system' and new.body is not null and char_length(new.body) > 4000 then
    raise exception 'caption_too_long' using errcode = '22023';
  end if;
  if new.deleted_at is not null then
    new.deleted_at := null;
  end if;
  return new;
end;
$$;

create or replace function vynk_private.guard_message_update()
returns trigger language plpgsql as $$
begin
  if current_user in ('authenticated', 'anon') then
    new.id := old.id;
    new.conversation_id := old.conversation_id;
    new.sender_id := old.sender_id;
    new.client_uuid := old.client_uuid;
    new.kind := old.kind;
    new.reply_to_id := old.reply_to_id;
    new.media_path := old.media_path;
    new.media_mime := old.media_mime;
    new.media_size := old.media_size;
    new.media_name := old.media_name;
    new.media_duration_ms := old.media_duration_ms;
    new.media_width := old.media_width;
    new.media_height := old.media_height;
    new.thumb_path := old.thumb_path;
    new.created_at := old.created_at;
    new.edited_at := old.edited_at;
    if old.kind = 'system' then
      raise exception 'system_message_immutable' using errcode = '42501';
    end if;
    if old.deleted_at is not null then
      raise exception 'message_deleted' using errcode = '42501';
    end if;
    if new.deleted_at is not null then
      new.deleted_at := now();
      new.body := null;
    elsif new.body is distinct from old.body then
      if new.body is null or char_length(trim(new.body)) < 1 then
        raise exception 'empty_message' using errcode = '22023';
      end if;
      new.edited_at := now();
    end if;
  end if;
  return new;
end;
$$;

create or replace function vynk_private.guard_status_insert()
returns trigger language plpgsql as $$
begin
  new.created_at := now();
  new.expires_at := new.created_at + interval '24 hours';
  if new.kind = 'text' then
    if new.body is null or char_length(trim(new.body)) < 1 then
      raise exception 'empty_status' using errcode = '22023';
    end if;
    new.media_path := null;
    new.media_mime := null;
    new.thumb_path := null;
  else
    if new.media_path is null then
      raise exception 'media_required' using errcode = '22023';
    end if;
  end if;
  return new;
end;
$$;

drop trigger if exists on_auth_user_created on auth.users;
create trigger on_auth_user_created
  after insert on auth.users
  for each row execute function public.handle_new_user();

drop trigger if exists profiles_set_updated_at on public.profiles;
create trigger profiles_set_updated_at before update on public.profiles
  for each row execute function vynk_private.set_updated_at();

drop trigger if exists profiles_guard_update on public.profiles;
create trigger profiles_guard_update before update on public.profiles
  for each row execute function vynk_private.guard_profile_update();

drop trigger if exists conversations_set_updated_at on public.conversations;
create trigger conversations_set_updated_at before update on public.conversations
  for each row execute function vynk_private.set_updated_at();

drop trigger if exists conversation_members_guard_update on public.conversation_members;
create trigger conversation_members_guard_update before update on public.conversation_members
  for each row execute function vynk_private.guard_member_update();

drop trigger if exists conversation_members_touch on public.conversation_members;
create trigger conversation_members_touch after insert on public.conversation_members
  for each row execute function vynk_private.touch_conversation();

drop trigger if exists messages_guard_insert on public.messages;
create trigger messages_guard_insert before insert on public.messages
  for each row execute function vynk_private.guard_message_insert();

drop trigger if exists messages_guard_update on public.messages;
create trigger messages_guard_update before update on public.messages
  for each row execute function vynk_private.guard_message_update();

drop trigger if exists messages_set_updated_at on public.messages;
create trigger messages_set_updated_at before update on public.messages
  for each row execute function vynk_private.set_updated_at();

drop trigger if exists messages_touch_conversation on public.messages;
create trigger messages_touch_conversation after insert on public.messages
  for each row execute function vynk_private.touch_conversation();

drop trigger if exists calls_set_updated_at on public.calls;
create trigger calls_set_updated_at before update on public.calls
  for each row execute function vynk_private.set_updated_at();

drop trigger if exists statuses_guard_insert on public.statuses;
create trigger statuses_guard_insert before insert on public.statuses
  for each row execute function vynk_private.guard_status_insert();

drop trigger if exists typing_status_set_updated_at on public.typing_status;
create trigger typing_status_set_updated_at before insert or update on public.typing_status
  for each row execute function vynk_private.set_updated_at();
