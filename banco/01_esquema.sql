-- Rastro. Cada linha pertence a um usuário e só ele lê (RLS).
create table if not exists public.aparelhos (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null default auth.uid() references auth.users(id) on delete cascade,
  nome text not null check (char_length(nome) between 1 and 60),
  tipo text not null check (tipo in ('celular','pc')),
  token_hash text not null unique,
  app_atual text, nome_atual text, desde timestamptz, visto_em timestamptz,
  criado_em timestamptz not null default now()
);
create table if not exists public.sessoes (
  aparelho_id uuid not null references public.aparelhos(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  app text not null, inicio timestamptz not null, fim timestamptz not null,
  primary key (aparelho_id, inicio, app),
  check (fim >= inicio and fim - inicio <= interval '24 hours')
);
create index if not exists sessoes_dia on public.sessoes (user_id, inicio);
create table if not exists public.apps (
  user_id uuid not null default auth.uid() references auth.users(id) on delete cascade,
  app text not null, nome text not null,
  categoria text not null default 'outros' check (categoria in ('ia','jogos','redes','trabalho','outros')),
  capa text check (capa is null or char_length(capa) < 400000),
  primary key (user_id, app)
);
create table if not exists public.metas (
  user_id uuid not null default auth.uid() references auth.users(id) on delete cascade,
  alvo text not null, minutos int not null check (minutos between 1 and 1440),
  primary key (user_id, alvo)
);

alter table public.aparelhos enable row level security;
alter table public.sessoes enable row level security;
alter table public.apps enable row level security;
alter table public.metas enable row level security;
drop policy if exists dono on public.aparelhos;
drop policy if exists dono on public.sessoes;
drop policy if exists dono on public.apps;
drop policy if exists dono on public.metas;
create policy dono on public.aparelhos for all to authenticated using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));
create policy dono on public.sessoes for select to authenticated using (user_id = (select auth.uid()));
create policy dono on public.apps for all to authenticated using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));
create policy dono on public.metas for all to authenticated using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));
revoke all on public.aparelhos, public.sessoes, public.apps, public.metas from anon;
grant select, insert, update, delete on public.aparelhos, public.apps, public.metas to authenticated;
grant select on public.sessoes to authenticated;

-- Celular e PC entregam aqui, com um token próprio que só permite escrever.
create or replace function public.registrar(token text, sessoes jsonb, agora jsonb default null, fuso text default 'America/Sao_Paulo')
returns jsonb language plpgsql security definer set search_path = '' as $$
declare a public.aparelhos; n int := 0; avisos jsonb; dia timestamptz;
begin
  select * into a from public.aparelhos p
   where p.token_hash = encode(sha256(convert_to(token, 'UTF8')), 'hex');
  if a.id is null then raise exception 'token invalido' using errcode = '28000'; end if;
  if jsonb_array_length(coalesce(sessoes, '[]')) > 2000 then raise exception 'lote grande demais'; end if;

  insert into public.apps (user_id, app, nome, categoria)
  select distinct on (x->>'app') a.user_id, left(x->>'app', 200), left(coalesce(x->>'nome', x->>'app'), 100),
         case when x->>'categoria' in ('ia','jogos','redes','trabalho') then x->>'categoria' else 'outros' end
    from jsonb_array_elements(coalesce(sessoes, '[]')) x where x->>'app' is not null
  on conflict do nothing;

  insert into public.sessoes as s (aparelho_id, user_id, app, inicio, fim)
  select a.id, a.user_id, left(x->>'app', 200), to_timestamp((x->>'inicio')::float8 / 1000), max(to_timestamp((x->>'fim')::float8 / 1000))
    from jsonb_array_elements(coalesce(sessoes, '[]')) x
   where x->>'app' is not null and (x->>'fim')::float8 between (x->>'inicio')::float8 and (x->>'inicio')::float8 + 86400000
     and to_timestamp((x->>'fim')::float8 / 1000) < now() + interval '10 minutes'
   group by 1, 2, 3, 4
  on conflict (aparelho_id, inicio, app) do update set fim = greatest(s.fim, excluded.fim);
  get diagnostics n = row_count;

  update public.aparelhos p set visto_em = now(), app_atual = left(agora->>'app', 200), nome_atual = left(agora->>'nome', 100),
         desde = case when agora->>'desde' is null then null else to_timestamp((agora->>'desde')::float8 / 1000) end
   where p.id = a.id;

  dia := date_trunc('day', now() at time zone fuso) at time zone fuso;
  select coalesce(jsonb_agg(jsonb_build_object('alvo', m.alvo, 'limite', m.minutos, 'minutos', u.min)), '[]') into avisos
    from public.metas m
    cross join lateral (
      select floor(coalesce(sum(extract(epoch from s.fim - greatest(s.inicio, dia))), 0) / 60)::int as min
        from public.sessoes s join public.apps p on p.user_id = s.user_id and p.app = s.app
       where s.user_id = a.user_id and s.fim > dia and (p.categoria = m.alvo or p.nome = m.alvo)) u
   where m.user_id = a.user_id and u.min >= m.minutos;
  return jsonb_build_object('gravadas', n, 'avisos', avisos);
end $$;
revoke all on function public.registrar(text, jsonb, jsonb, text) from public;
grant execute on function public.registrar(text, jsonb, jsonb, text) to anon, authenticated;
