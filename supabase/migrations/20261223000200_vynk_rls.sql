-- VYNK 0.1.0 - Row Level Security policies and table grants

alter table public.profiles enable row level security;
alter table public.contacts enable row level security;
alter table public.blocks enable row level security;
alter table public.conversations enable row level security;
alter table public.conversation_members enable row level security;
alter table public.messages enable row level security;
alter table public.message_receipts enable row level security;
alter table public.typing_status enable row level security;
alter table public.statuses enable row level security;
alter table public.status_audience enable row level security;
alter table public.status_views enable row level security;
alter table public.calls enable row level security;
alter table public.call_signals enable row level security;
alter table public.reports enable row level security;

-- Start from a clean, explicit privilege set. anon gets no table access at all.
revoke all on all tables in schema public from anon, authenticated;
revoke all on all sequences in schema public from anon, authenticated;

grant select, update on public.profiles to authenticated;

grant select on public.public_profiles to authenticated;

grant select, insert, update, delete on public.contacts to authenticated;
grant select, insert, delete on public.blocks to authenticated;
grant select on public.conversations to authenticated;
grant select, update on public.conversation_members to authenticated;
grant select, insert, update, delete on public.messages to authenticated;
grant select on public.message_receipts to authenticated;
grant select, insert, update, delete on public.typing_status to authenticated;
grant select, delete on public.statuses to authenticated;
grant select on public.status_views to authenticated;
grant select on public.calls to authenticated;
grant select on public.call_signals to authenticated;
grant select, insert, update on public.reports to authenticated;

-- ---------------------------------------------------------------------------
-- profiles (own row only; public data goes through public_profiles view)
-- ---------------------------------------------------------------------------
drop policy if exists profiles_select_own on public.profiles;
create policy profiles_select_own on public.profiles
  for select to authenticated using (id = auth.uid());

drop policy if exists profiles_update_own on public.profiles;
create policy profiles_update_own on public.profiles
  for update to authenticated using (id = auth.uid()) with check (id = auth.uid());

-- ---------------------------------------------------------------------------
-- contacts / blocks (owner only)
-- ---------------------------------------------------------------------------
drop policy if exists contacts_select_own on public.contacts;
create policy contacts_select_own on public.contacts
  for select to authenticated using (owner_id = auth.uid());

drop policy if exists contacts_insert_own on public.contacts;
create policy contacts_insert_own on public.contacts
  for insert to authenticated with check (owner_id = auth.uid() and contact_id <> auth.uid());

drop policy if exists contacts_update_own on public.contacts;
create policy contacts_update_own on public.contacts
  for update to authenticated using (owner_id = auth.uid()) with check (owner_id = auth.uid());

drop policy if exists contacts_delete_own on public.contacts;
create policy contacts_delete_own on public.contacts
  for delete to authenticated using (owner_id = auth.uid());

drop policy if exists blocks_select_own on public.blocks;
create policy blocks_select_own on public.blocks
  for select to authenticated using (blocker_id = auth.uid());

drop policy if exists blocks_insert_own on public.blocks;
create policy blocks_insert_own on public.blocks
  for insert to authenticated with check (blocker_id = auth.uid() and blocked_id <> auth.uid());

drop policy if exists blocks_delete_own on public.blocks;
create policy blocks_delete_own on public.blocks
  for delete to authenticated using (blocker_id = auth.uid());

-- ---------------------------------------------------------------------------
-- conversations / members (writes happen through SECURITY DEFINER RPCs)
-- ---------------------------------------------------------------------------
drop policy if exists conversations_select_member on public.conversations;
create policy conversations_select_member on public.conversations
  for select to authenticated using (vynk_private.is_member(id, auth.uid()));

drop policy if exists conversation_members_select_own on public.conversation_members;
create policy conversation_members_select_own on public.conversation_members
  for select to authenticated using (user_id = auth.uid());

drop policy if exists conversation_members_update_own on public.conversation_members;
create policy conversation_members_update_own on public.conversation_members
  for update to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());

-- ---------------------------------------------------------------------------
-- messages / receipts / typing
-- ---------------------------------------------------------------------------
drop policy if exists messages_select_member on public.messages;
create policy messages_select_member on public.messages
  for select to authenticated using (
    vynk_private.is_member(conversation_id, auth.uid())
    and (sender_id = auth.uid() or not vynk_private.is_blocked(auth.uid(), sender_id))
  );

drop policy if exists messages_insert_member on public.messages;
create policy messages_insert_member on public.messages
  for insert to authenticated with check (
    sender_id = auth.uid()
    and kind <> 'system'
    and vynk_private.can_send_to_conversation(conversation_id, auth.uid())
    and (reply_to_id is null or vynk_private.reply_in_conversation(reply_to_id, conversation_id))
  );

drop policy if exists messages_update_own on public.messages;
create policy messages_update_own on public.messages
  for update to authenticated
  using (sender_id = auth.uid() and vynk_private.is_member(conversation_id, auth.uid()))
  with check (sender_id = auth.uid() and vynk_private.is_member(conversation_id, auth.uid()));

drop policy if exists messages_delete_own on public.messages;
create policy messages_delete_own on public.messages
  for delete to authenticated using (sender_id = auth.uid());

drop policy if exists message_receipts_select_member on public.message_receipts;
create policy message_receipts_select_member on public.message_receipts
  for select to authenticated using (vynk_private.can_see_message(message_id, auth.uid()));

drop policy if exists typing_select_member on public.typing_status;
create policy typing_select_member on public.typing_status
  for select to authenticated using (vynk_private.is_member(conversation_id, auth.uid()));

drop policy if exists typing_insert_own on public.typing_status;
create policy typing_insert_own on public.typing_status
  for insert to authenticated with check (user_id = auth.uid() and vynk_private.is_member(conversation_id, auth.uid()));

drop policy if exists typing_update_own on public.typing_status;
create policy typing_update_own on public.typing_status
  for update to authenticated
  using (user_id = auth.uid())
  with check (user_id = auth.uid() and vynk_private.is_member(conversation_id, auth.uid()));

drop policy if exists typing_delete_own on public.typing_status;
create policy typing_delete_own on public.typing_status
  for delete to authenticated using (user_id = auth.uid());

-- ---------------------------------------------------------------------------
-- statuses / audience / views
-- ---------------------------------------------------------------------------
drop policy if exists statuses_select_visible on public.statuses;
create policy statuses_select_visible on public.statuses
  for select to authenticated using (
    user_id = auth.uid() or vynk_private.can_view_status(id, auth.uid())
  );

drop policy if exists statuses_delete_own on public.statuses;
create policy statuses_delete_own on public.statuses
  for delete to authenticated using (user_id = auth.uid());

drop policy if exists status_views_select on public.status_views;
create policy status_views_select on public.status_views
  for select to authenticated using (
    viewer_id = auth.uid()
    or exists (select 1 from public.statuses s where s.id = status_id and s.user_id = auth.uid())
  );

-- status_audience has no direct client access; it is managed by create_status().

-- ---------------------------------------------------------------------------
-- calls / signals (all writes happen through SECURITY DEFINER RPCs)
-- ---------------------------------------------------------------------------
drop policy if exists calls_select_participant on public.calls;
create policy calls_select_participant on public.calls
  for select to authenticated using (caller_id = auth.uid() or callee_id = auth.uid());

drop policy if exists call_signals_select_participant on public.call_signals;
create policy call_signals_select_participant on public.call_signals
  for select to authenticated using (vynk_private.is_call_participant(call_id, auth.uid()));

-- ---------------------------------------------------------------------------
-- reports (reporters see their own reports, moderators see and resolve all)
-- ---------------------------------------------------------------------------
drop policy if exists reports_insert_own on public.reports;
create policy reports_insert_own on public.reports
  for insert to authenticated with check (
    reporter_id = auth.uid()
    and status = 'open'
    and resolved_at is null
    and resolution_note is null
    and reported_user_id <> auth.uid()
  );

drop policy if exists reports_select on public.reports;
create policy reports_select on public.reports
  for select to authenticated using (
    reporter_id = auth.uid() or vynk_private.is_moderator(auth.uid())
  );

drop policy if exists reports_update_moderator on public.reports;
create policy reports_update_moderator on public.reports
  for update to authenticated
  using (vynk_private.is_moderator(auth.uid()))
  with check (vynk_private.is_moderator(auth.uid()));

-- Helper privileges (needed by RLS policies and the public_profiles view)
grant execute on all functions in schema vynk_private to authenticated;
revoke all on all functions in schema vynk_private from public, anon;
grant usage on schema vynk_private to authenticated;

notify pgrst, 'reload schema';
