create table public.mellow_played_tracks (
    user_id uuid not null references auth.users (id) on delete cascade,
    track_id text not null check (length(track_id) between 1 and 512),
    title text not null check (length(title) <= 512),
    artist text not null check (length(artist) <= 512),
    played_at timestamptz not null default now(),
    primary key (user_id, track_id)
);

create table public.mellow_audio_library (
    user_id uuid not null references auth.users (id) on delete cascade,
    track_id text not null check (length(track_id) between 1 and 512),
    object_path text not null check (
        split_part(object_path, '/', 1) = user_id::text and
        object_path ~ '^[0-9a-f-]{36}/[0-9a-f-]{36}$'
    ),
    primary key (user_id, track_id)
);

alter table public.mellow_played_tracks enable row level security;
alter table public.mellow_audio_library enable row level security;
revoke all on public.mellow_played_tracks, public.mellow_audio_library from public, anon, authenticated;
grant select, insert, update, delete on public.mellow_played_tracks to authenticated;
grant select, insert, update on public.mellow_audio_library to authenticated;

create policy "Mellow user playback records"
    on public.mellow_played_tracks for all to authenticated
    using ((select auth.uid()) = user_id)
    with check ((select auth.uid()) = user_id);

create policy "Mellow user audio references"
    on public.mellow_audio_library for all to authenticated
    using ((select auth.uid()) = user_id)
    with check ((select auth.uid()) = user_id);

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('mellow-audio', 'mellow-audio', false, 41943040, array['audio/*']);

create policy "Mellow user can read own audio"
    on storage.objects for select to authenticated
    using (bucket_id = 'mellow-audio' and (storage.foldername(name))[1] = (select auth.uid())::text);

create policy "Mellow user can upload own audio"
    on storage.objects for insert to authenticated
    with check (bucket_id = 'mellow-audio' and (storage.foldername(name))[1] = (select auth.uid())::text);

create policy "Mellow user can remove own audio"
    on storage.objects for delete to authenticated
    using (bucket_id = 'mellow-audio' and (storage.foldername(name))[1] = (select auth.uid())::text);
