-- VYNK 0.1.0 - private Storage buckets and object policies
-- All buckets are private. Objects are only reachable with an authenticated JWT
-- and the RLS policies below decide who may read or write each object.

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values
  ('avatars', 'avatars', false, 2097152,
   array['image/jpeg', 'image/png']),
  ('media', 'media', false, 15728640,
   array['image/jpeg', 'image/png', 'image/gif', 'image/webp',
         'audio/mp4', 'audio/3gpp', 'audio/amr', 'audio/mpeg', 'audio/aac', 'audio/ogg', 'audio/x-wav',
         'video/mp4', 'video/3gpp', 'video/webm',
         'application/pdf', 'text/plain', 'application/msword',
         'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
         'application/vnd.ms-excel',
         'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
         'application/zip', 'application/octet-stream']),
  ('statuses', 'statuses', false, 15728640,
   array['image/jpeg', 'image/png', 'video/mp4', 'video/3gpp'])
on conflict (id) do update
  set public = false,
      file_size_limit = excluded.file_size_limit,
      allowed_mime_types = excluded.allowed_mime_types;

-- ---------------------------------------------------------------------------
-- avatars: {user_id}/... for people, groups/{conversation_id}/... for groups
-- ---------------------------------------------------------------------------
drop policy if exists "vynk_avatars_select" on storage.objects;
create policy "vynk_avatars_select" on storage.objects
  for select to authenticated using (bucket_id = 'avatars');

drop policy if exists "vynk_avatars_insert" on storage.objects;
create policy "vynk_avatars_insert" on storage.objects
  for insert to authenticated with check (
    bucket_id = 'avatars'
    and (
      split_part(name, '/', 1) = auth.uid()::text
      or vynk_private.is_group_path_admin(name, auth.uid())
    )
  );

drop policy if exists "vynk_avatars_update" on storage.objects;
create policy "vynk_avatars_update" on storage.objects
  for update to authenticated
  using (
    bucket_id = 'avatars'
    and (
      split_part(name, '/', 1) = auth.uid()::text
      or vynk_private.is_group_path_admin(name, auth.uid())
    )
  )
  with check (
    bucket_id = 'avatars'
    and (
      split_part(name, '/', 1) = auth.uid()::text
      or vynk_private.is_group_path_admin(name, auth.uid())
    )
  );

drop policy if exists "vynk_avatars_delete" on storage.objects;
create policy "vynk_avatars_delete" on storage.objects
  for delete to authenticated using (
    bucket_id = 'avatars'
    and (
      split_part(name, '/', 1) = auth.uid()::text
      or vynk_private.is_group_path_admin(name, auth.uid())
    )
  );

-- ---------------------------------------------------------------------------
-- media: {conversation_id}/{client_uuid}/{file}
-- Only members of that conversation can read or upload.
-- ---------------------------------------------------------------------------
drop policy if exists "vynk_media_select" on storage.objects;
create policy "vynk_media_select" on storage.objects
  for select to authenticated using (
    bucket_id = 'media' and vynk_private.can_access_media_path(name, auth.uid())
  );

drop policy if exists "vynk_media_insert" on storage.objects;
create policy "vynk_media_insert" on storage.objects
  for insert to authenticated with check (
    bucket_id = 'media' and vynk_private.can_access_media_path(name, auth.uid())
  );

drop policy if exists "vynk_media_update" on storage.objects;
create policy "vynk_media_update" on storage.objects
  for update to authenticated
  using (bucket_id = 'media' and vynk_private.can_access_media_path(name, auth.uid()))
  with check (bucket_id = 'media' and vynk_private.can_access_media_path(name, auth.uid()));

-- ---------------------------------------------------------------------------
-- statuses: {user_id}/{status_id}/{file}
-- Readers must be allowed to view the matching status row.
-- ---------------------------------------------------------------------------
drop policy if exists "vynk_statuses_select" on storage.objects;
create policy "vynk_statuses_select" on storage.objects
  for select to authenticated using (
    bucket_id = 'statuses'
    and (
      split_part(name, '/', 1) = auth.uid()::text
      or vynk_private.can_view_status_path(name, auth.uid())
      or exists (
        select 1 from public.statuses s
        where s.thumb_path = name and vynk_private.can_view_status(s.id, auth.uid())
      )
    )
  );

drop policy if exists "vynk_statuses_insert" on storage.objects;
create policy "vynk_statuses_insert" on storage.objects
  for insert to authenticated with check (
    bucket_id = 'statuses' and split_part(name, '/', 1) = auth.uid()::text
  );

drop policy if exists "vynk_statuses_update" on storage.objects;
create policy "vynk_statuses_update" on storage.objects
  for update to authenticated
  using (bucket_id = 'statuses' and split_part(name, '/', 1) = auth.uid()::text)
  with check (bucket_id = 'statuses' and split_part(name, '/', 1) = auth.uid()::text);

drop policy if exists "vynk_statuses_delete" on storage.objects;
create policy "vynk_statuses_delete" on storage.objects
  for delete to authenticated using (
    bucket_id = 'statuses' and split_part(name, '/', 1) = auth.uid()::text
  );

notify pgrst, 'reload schema';
