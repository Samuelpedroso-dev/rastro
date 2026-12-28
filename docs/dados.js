/* Camada de dados. Lê o banco quando há login, senão gera uma demonstração. */
const CAT = { ia: ['IA', '#8b6ff0', [139, 111, 240]], jogos: ['Jogos', '#e2504d', [232, 72, 68]], redes: ['Redes', '#fff3bf', [255, 243, 191]], trabalho: ['Trabalho', '#59b8a6', [89, 184, 166]], outros: ['Outros', '#c98088', [201, 128, 136]] };
const Dados = {
  sb: window.RASTRO.url && window.supabase ? window.supabase.createClient(window.RASTRO.url, window.RASTRO.chave) : null,
  usuario: null, demo: true, aparelhos: [], sessoes: [], apps: new Map(), metas: {},
  dia(d = 0) { const x = new Date(); x.setHours(0, 0, 0, 0); x.setDate(x.getDate() + d); return x.getTime(); },

  async iniciar() {
    if (this.sb) { const { data } = await this.sb.auth.getSession(); this.usuario = data.session?.user || null; }
    await this.carregar();
  },
  async carregar() {
    if (!this.usuario) { if (!this.demo || !this.aparelhos.length) this.gerarDemo(); return; }
    const ok = r => { if (r.error) throw r.error; return r.data; };
    const de = new Date(this.dia(-6)).toISOString();
    const [ap, apps, metas] = (await Promise.all([this.sb.from('aparelhos').select('id,nome,tipo,app_atual,nome_atual,desde,visto_em').order('criado_em'), this.sb.from('apps').select('*'), this.sb.from('metas').select('*')])).map(ok);
    const linhas = [];
    for (let i = 0; ; i += 1000) {
      const p = ok(await this.sb.from('sessoes').select('aparelho_id,app,inicio,fim').gte('fim', de).order('inicio').order('app').range(i, i + 999));
      linhas.push(...p); if (p.length < 1000) break;
    }
    this.demo = false;
    this.aparelhos = ap.map(a => ({ ...a, desde: a.desde && Date.parse(a.desde), visto: a.visto_em ? Date.parse(a.visto_em) : 0 }));
    this.apps = new Map(apps.map(a => [a.app, a]));
    this.metas = Object.fromEntries(metas.map(m => [m.alvo, m.minutos]));
    this.sessoes = linhas.map(l => ({ ap: l.aparelho_id, app: l.app, i: Date.parse(l.inicio), f: Date.parse(l.fim) }));
  },
  gerarDemo() {
    const L = [['com.anthropic.claude', 'Claude', 'ia', 'c'], ['com.miHoYo.GenshinImpact', 'Genshin Impact', 'jogos', 'c'], ['com.instagram.android', 'Instagram', 'redes', 'c'], ['com.whatsapp', 'WhatsApp', 'redes', 'c'], ['com.mojang.minecraftpe', 'Minecraft', 'jogos', 'c'], ['com.spotify.music', 'Spotify', 'outros', 'c'], ['web:claude', 'Claude', 'ia', 'p'], ['web:gemini', 'Gemini', 'ia', 'p'], ['pc:code', 'VS Code', 'trabalho', 'p'], ['web:github', 'GitHub', 'trabalho', 'p'], ['pc:excel', 'Excel', 'trabalho', 'p'], ['web:chatgpt', 'ChatGPT', 'ia', 'p']];
    let x = 7; const rnd = () => (x = x * 16807 % 2147483647) / 2147483647;
    this.demo = true; this.apps = new Map(L.map(l => [l[0], { app: l[0], nome: l[1], categoria: l[2] }])); this.metas = { ia: 180, redes: 90 }; this.sessoes = [];
    const agora = Date.now();
    for (let d = -6; d <= 0; d++) for (const [ap, h0, h1] of [['p', 8, 18], ['c', 7, 23.5]]) {
      let t = this.dia(d) + h0 * 36e5 + rnd() * 18e5; const fim = Math.min(this.dia(d) + h1 * 36e5, agora), meus = L.filter(l => l[3] == ap);
      while (t < fim) { const l = meus[Math.floor(rnd() ** 1.4 * meus.length)], dur = (3 + rnd() * (ap == 'p' ? 45 : 22)) * 6e4; this.sessoes.push({ ap, app: l[0], i: t, f: Math.min(t + dur, fim) }); t += dur + rnd() * (ap == 'p' ? 25 : 65) * 6e4; }
    }
    this.aparelhos = [{ id: 'c', nome: 'Celular', tipo: 'celular', nome_atual: 'Claude', app_atual: 'com.anthropic.claude', desde: agora - 24e4, visto: agora }, { id: 'p', nome: 'PC', tipo: 'pc', nome_atual: 'VS Code', app_atual: 'pc:code', desde: agora - 11e5, visto: agora }];
  },

  /* ----- contas ----- */
  info(app) { return this.apps.get(app) || { app, nome: app, categoria: 'outros' }; },
  /** Segundos por nome de app num intervalo, juntando celular e PC. */
  soma(de, ate) {
    const m = new Map();
    for (const s of this.sessoes) { const t = Math.min(s.f, ate) - Math.max(s.i, de); if (t <= 0) continue; const a = this.info(s.app), o = m.get(a.nome) || { nome: a.nome, cat: a.categoria, capa: a.capa, seg: 0 }; o.seg += t / 1000; o.capa ||= a.capa; m.set(a.nome, o); }
    return [...m.values()].sort((a, b) => b.seg - a.seg);
  },
  noDia(d) { return this.soma(this.dia(d), this.dia(d + 1)); },
  porCat(lista) { const o = { ia: 0, jogos: 0, redes: 0, trabalho: 0, outros: 0 }; for (const a of lista) o[a.cat] += a.seg; return o; },
  vivo(a) { return Date.now() - a.visto < 18e4 && !!a.nome_atual; },

  /* ----- escrita ----- */
  async _ok(p) { const { error } = await p; if (error) throw error; },
  async meta(alvo, minutos) {
    if (!this.demo) await this._ok(minutos ? this.sb.from('metas').upsert({ alvo, minutos }) : this.sb.from('metas').delete().eq('alvo', alvo));
    if (minutos) this.metas[alvo] = minutos; else delete this.metas[alvo];
  },
  async editar(nome, campos) {
    const alvo = [...this.apps.values()].filter(a => a.nome === nome);
    if (!this.demo) await this._ok(this.sb.from('apps').update(campos).in('app', alvo.map(a => a.app)));
    alvo.forEach(a => Object.assign(a, campos));
  },
  async novoAparelho(nome, tipo) {
    const b = crypto.getRandomValues(new Uint8Array(32)), hex = u => [...u].map(v => v.toString(16).padStart(2, '0')).join(''), token = hex(b);
    const token_hash = hex(new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(token))));
    await this._ok(this.sb.from('aparelhos').insert({ nome, tipo, token_hash })); await this.carregar(); return token;
  },
  async tirarAparelho(id) { await this._ok(this.sb.from('aparelhos').delete().eq('id', id)); await this.carregar(); },
  async entrar(email, password, novo) {
    const r = novo ? await this.sb.auth.signUp({ email, password, options: { emailRedirectTo: location.href.split('#')[0] } }) : await this.sb.auth.signInWithPassword({ email, password });
    if (r.error) throw r.error; this.usuario = r.data.session?.user || null; if (this.usuario) await this.carregar(); return !!this.usuario;
  },
  async sair() { await this.sb.auth.signOut(); this.usuario = null; this.aparelhos = []; this.gerarDemo(); }
};
