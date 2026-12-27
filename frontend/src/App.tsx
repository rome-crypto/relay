import { lazy, Suspense, useCallback, useEffect, useRef, useState } from 'react';
import type { FormEvent, ReactNode } from 'react';
import { api, change, RequestError } from './api';
import type { Bootstrap, Host, Shell } from './api';
import { errorMessage, LanguagePicker, LanguageProvider, useLanguage } from './language';
import { ProjectWorkspace } from './ProjectWorkspace';
import type { Project } from './ProjectWorkspace';

const TerminalWorkspace = lazy(() => import('./TerminalWorkspace'));

const destinations = ['Workspace', 'Sessions', 'Resources', 'Settings'] as const;
type Destination = typeof destinations[number];
type Theme = 'system' | 'dark' | 'light';
const glyphs: Record<Destination, string> = {
  Workspace: 'M3 4h18v16H3z M3 9h18 M9 9v11',
  Sessions: 'm4 7 5 5-5 5m8 0h8',
  Resources: 'M4 5h16v6H4z M4 14h16v5H4z M7 8h1 M7 17h1',
  Settings: 'M5 6h14M5 12h14M5 18h14M9 4v4m6 2v4m-5 2v4',
};
const capabilityLabels: Record<string, string> = {
  terminal: 'Persistent terminal', git: 'Git', tailscale: 'Tailscale', docker: 'Docker CLI',
  opencode: 'OpenCode', codex: 'Codex CLI', claude: 'Claude Code',
};
const time = {
  en: new Intl.DateTimeFormat('en', { dateStyle: 'medium', timeStyle: 'short' }),
  ru: new Intl.DateTimeFormat('ru', { dateStyle: 'medium', timeStyle: 'short' }),
};

function Logo() {
  return <span className="brand"><img src="/relay.svg" width="32" height="32" alt="" />Relay</span>;
}

function AuthHeader() {
  return <header className="auth-header"><Logo /><LanguagePicker className="auth-language" /></header>;
}

function Icon({ name }: { name: Destination }) {
  return <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round"
    strokeLinejoin="round" width="20" height="20" aria-hidden="true"><path d={glyphs[name]} /></svg>;
}

function Status({ online }: { online: boolean }) {
  const { t } = useLanguage();
  return <span className="status" data-online={online}><i />{t(online ? 'Online' : 'Offline')}</span>;
}

function Notice({ children, error = false }: { children: ReactNode; error?: boolean }) {
  return <p className={error ? 'notice error' : 'notice'} role={error ? 'alert' : 'status'}>{children}</p>;
}

function initialTheme(): Theme {
  try {
    const saved = localStorage.getItem('relay-theme');
    return saved === 'light' || saved === 'dark' ? saved : 'system';
  } catch {
    return 'system';
  }
}

function WorkspaceLink({ name }: { name: Destination }) {
  const { t } = useLanguage();
  return <a className="app-link" href={name === 'Workspace' ? '#' : `#${name.toLowerCase()}`}>{t(name)}</a>;
}

function AuthScreen({ boot, reload }: { boot: Bootstrap; reload: () => void }) {
  const { t } = useLanguage();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const setup = boot.phase === 'setup';
  const badPassword = !setup && error instanceof RequestError && error.status === 401;

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const fields = new FormData(event.currentTarget);
    setBusy(true);
    setError(null);
    try {
      await change(setup ? 'setup' : 'login', boot.csrf, fields);
      reload();
    } catch (failure) {
      setError(failure);
    } finally {
      setBusy(false);
    }
  }

  return <main className="auth">
    <AuthHeader />
    <section className="auth-content" aria-labelledby="access-heading">
      <h1 id="access-heading">{t(setup ? 'Set up Relay' : 'Sign in to Relay')}</h1>
      <p className="muted">{t(setup ? 'Create the owner account for this development host.' : 'Access your private development workspace.')}</p>
      <form className="stack" onSubmit={submit}>
        <input type="hidden" name="username" value="owner" autoComplete="username" />
        {setup && <label>{t('Setup token')}<input name="token" type="password" autoComplete="off" spellCheck={false} required /></label>}
        <label>{t(setup ? 'Owner password' : 'Password')}
          <input name="password" type="password" autoComplete={setup ? 'new-password' : 'current-password'}
            minLength={setup ? 12 : undefined} maxLength={256} required />
        </label>
        {setup && <p className="hint">{t('Use the token from your host’s setup file and a password of at least 12 characters.')}</p>}
        {error != null && <Notice error>{badPassword ? t('Password incorrect.') : errorMessage(error, t)}</Notice>}
        <button className="primary" disabled={busy}>{t(busy ? 'Please wait…' : setup ? 'Create owner account' : 'Sign in')}</button>
      </form>
    </section>
    <p className="auth-footer"><i />{t('Private development workspace')}</p>
  </main>;
}

function currentDestination(): Destination {
  return destinations.find(name => `#${name.toLowerCase()}` === location.hash) ?? 'Workspace';
}

export function App() {
  return <LanguageProvider><RelayApp /></LanguageProvider>;
}

function RelayApp() {
  const { t } = useLanguage();
  const [boot, setBoot] = useState<Bootstrap>();
  const [bootError, setBootError] = useState<unknown>(null);
  const [destination, setDestination] = useState(currentDestination);
  const [theme, setTheme] = useState<Theme>(initialTheme);
  const [darkSystem, setDarkSystem] = useState(() => matchMedia('(prefers-color-scheme: dark)').matches);
  const [online, setOnline] = useState(navigator.onLine);
  const [refreshKey, setRefreshKey] = useState(0);
  const bootRequest = useRef<AbortController | null>(null);
  const refresh = useCallback(() => setRefreshKey(key => key + 1), []);
  const effectiveTheme = theme === 'system' ? darkSystem ? 'dark' : 'light' : theme;

  const bootstrap = useCallback(async () => {
    bootRequest.current?.abort();
    const request = new AbortController();
    bootRequest.current = request;
    setBootError(null);
    try {
      const snapshot = await api<Bootstrap>('bootstrap', { signal: request.signal });
      if (!request.signal.aborted) setBoot(snapshot);
    } catch (failure) {
      if (!request.signal.aborted) setBootError(failure);
    }
  }, []);

  useEffect(() => {
    void bootstrap();
    function connectionChanged() {
      setOnline(navigator.onLine);
      if (navigator.onLine) { void bootstrap(); refresh(); }
    }
    const appearance = matchMedia('(prefers-color-scheme: dark)');
    const appearanceChanged = () => setDarkSystem(appearance.matches);
    const navigate = () => setDestination(currentDestination());
    window.addEventListener('online', connectionChanged);
    window.addEventListener('offline', connectionChanged);
    window.addEventListener('hashchange', navigate);
    appearance.addEventListener('change', appearanceChanged);
    return () => {
      bootRequest.current?.abort();
      window.removeEventListener('online', connectionChanged);
      window.removeEventListener('offline', connectionChanged);
      window.removeEventListener('hashchange', navigate);
      appearance.removeEventListener('change', appearanceChanged);
    };
  }, [bootstrap, refresh]);

  useEffect(() => {
    document.documentElement.dataset.theme = effectiveTheme;
    document.querySelector('meta[name=theme-color]')?.setAttribute('content', effectiveTheme === 'dark' ? '#17191b' : '#f5f6f4');
  }, [effectiveTheme]);

  useEffect(() => {
    const viewport = window.visualViewport;
    if (!viewport) return;
    const root = document.documentElement;
    const resize = () => {
      const focused = document.activeElement;
      const editing = focused instanceof HTMLTextAreaElement || focused instanceof HTMLInputElement;
      const keyboard = editing && viewport.scale === 1 && window.innerHeight - viewport.height > 100;
      root.toggleAttribute('data-keyboard', keyboard);
      if (keyboard) root.style.setProperty('--app-height', `${viewport.height}px`);
      else root.style.removeProperty('--app-height');
    };
    viewport.addEventListener('resize', resize);
    document.addEventListener('focusin', resize);
    return () => {
      root.removeAttribute('data-keyboard');
      root.style.removeProperty('--app-height');
      viewport.removeEventListener('resize', resize);
      document.removeEventListener('focusin', resize);
    };
  }, []);

  function chooseTheme(value: Theme) {
    setTheme(value);
    try { localStorage.setItem('relay-theme', value); } catch { /* The preference still applies in this tab. */ }
  }

  if (boot?.phase === 'ready') {
    return <SignedIn boot={boot} destination={destination} online={online} refreshKey={refreshKey}
      theme={theme} effectiveTheme={effectiveTheme} chooseTheme={chooseTheme} bootstrap={bootstrap} refresh={refresh} />;
  }
  if (!online || bootError != null || !boot) {
    const unavailable = !online || bootError != null;
    return <main className="auth">
      <AuthHeader />
      <section className="auth-content">
        <h1>{t(unavailable ? 'Relay is offline' : 'Connecting…')}</h1>
        {unavailable && <><Notice>{bootError != null ? errorMessage(bootError, t) : t('Reconnect to your private network to continue.')}</Notice>
          <button className="primary" onClick={() => void bootstrap()}>{t('Try again')}</button></>}
      </section>
    </main>;
  }
  return <AuthScreen key={boot.phase} boot={boot} reload={() => void bootstrap()} />;
}

type SignedInProps = {
  boot: Bootstrap;
  destination: Destination;
  online: boolean;
  refreshKey: number;
  theme: Theme;
  effectiveTheme: 'dark' | 'light';
  chooseTheme: (theme: Theme) => void;
  bootstrap: () => Promise<void>;
  refresh: () => void;
};

function SignedIn({ boot, destination, online, refreshKey, theme, effectiveTheme, chooseTheme, bootstrap, refresh }: SignedInProps) {
  const { t } = useLanguage();
  const [host, setHost] = useState<Host>();
  const [shells, setShells] = useState<Shell[]>();
  const [selected, setSelected] = useState<Shell>();
  const [creating, setCreating] = useState(false);
  const [draftProject, setDraftProject] = useState<Project>();
  const [busy, setBusy] = useState(false);
  const [reachable, setReachable] = useState(true);
  const [loadError, setLoadError] = useState<unknown>(null);
  const [actionError, setActionError] = useState<unknown>(null);
  const [expanded, setExpanded] = useState(false);
  const [screenReader, setScreenReader] = useState(() => {
    try { return localStorage.getItem('relay-terminal-screen-reader') === 'true'; } catch { return false; }
  });
  const confirm = useRef<HTMLDialogElement>(null);
  const main = useRef<HTMLElement>(null);
  const connected = online && reachable;

  useEffect(() => {
    if (!online) return;
    const abort = new AbortController();
    const params = { signal: abort.signal };
    async function readWorkspace() {
      const [hostResult, sessionsResult] = await Promise.allSettled([
        api<Host>('host', params), api<Shell[]>('sessions', params),
      ]);
      if (abort.signal.aborted) return;
      if ([hostResult, sessionsResult].some(result => result.status === 'rejected'
          && result.reason instanceof RequestError && result.reason.status === 401)) {
        void bootstrap();
        return;
      }
      setReachable(hostResult.status === 'fulfilled');
      if (hostResult.status === 'fulfilled') setHost(hostResult.value);
      if (sessionsResult.status === 'fulfilled') {
        const entries = sessionsResult.value;
        setShells(entries);
        setSelected(current => current && entries.some(shell => shell.id === current.id) ? current : undefined);
      }
      const failure = hostResult.status === 'rejected' ? hostResult.reason
        : sessionsResult.status === 'rejected' ? sessionsResult.reason : null;
      setLoadError(failure);
    }
    void readWorkspace();
    return () => abort.abort();
  }, [bootstrap, online, refreshKey]);

  useEffect(() => {
    const interval = window.setInterval(() => { if (!document.hidden) refresh(); }, 20_000);
    const visible = () => { if (!document.hidden) refresh(); };
    document.addEventListener('visibilitychange', visible);
    return () => {
      window.clearInterval(interval);
      document.removeEventListener('visibilitychange', visible);
    };
  }, [refresh]);

  useEffect(() => {
    document.title = `${t(destination)} · Relay`;
    return () => { document.title = 'Relay'; };
  }, [destination, t]);

  function select(shell: Shell) {
    setSelected(shell);
    setActionError(null);
    location.hash = 'sessions';
  }

  function startCreate(project?: Project) {
    setActionError(null);
    setDraftProject(project);
    setCreating(true);
    location.hash = 'sessions';
  }

  async function act(operation: () => Promise<void>) {
    setBusy(true);
    setActionError(null);
    try {
      await operation();
    } catch (failure) {
      if (failure instanceof RequestError && failure.status === 401) void bootstrap();
      setActionError(failure);
    } finally {
      setBusy(false);
    }
  }

  function create(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const fields = new FormData(event.currentTarget);
    void act(async () => {
      const shell = await change<Shell>('sessions', boot.csrf, fields);
      setShells(current => [shell, ...(current ?? [])]);
      setCreating(false);
      select(shell);
      refresh();
    });
  }

  function terminate() {
    if (!selected) return;
    const id = selected.id;
    confirm.current?.close();
    void act(async () => {
      await change(`sessions/${id}?confirm=true`, boot.csrf, undefined, 'DELETE');
      setSelected(current => current?.id === id ? undefined : current);
      setShells(current => current?.filter(shell => shell.id !== id));
      refresh();
    });
  }

  return <div className={`app${expanded && destination === 'Sessions' ? ' expanded' : ''}`}>
    <a className="skip" href="#main" onClick={event => { event.preventDefault(); main.current?.focus(); }}>{t('Skip to content')}</a>
    <aside className="rail" aria-label="Relay">
      <a className="brand-link" href="#" aria-label={t('Relay workspace')}><Logo /></a>
      <nav aria-label={t('Primary')}>
        {destinations.map(name => <a key={name} href={name === 'Workspace' ? '#' : `#${name.toLowerCase()}`}
          aria-current={destination === name ? 'page' : undefined}><Icon name={name} /><span>{t(name)}</span></a>)}
      </nav>
      <div className="rail-host"><Status online={connected} /><span className="mono truncate">{host?.name ?? t('Local host')}</span></div>
    </aside>
    <main id="main" ref={main} tabIndex={-1} className={destination === 'Sessions' ? 'main sessions-main' : 'main'}>
      <header className="topline">
        <h1>{t(destination)}</h1>
        <div className="header-actions">
          <Status online={connected} />
          {(destination === 'Workspace' || destination === 'Sessions') &&
            <button type="button" className="primary" onClick={() => startCreate()} disabled={!connected || !host?.capabilities.terminal}>{t('New terminal')}</button>}
        </div>
      </header>
      {!connected && <div className="connection-notice"><Notice error>{loadError != null ? errorMessage(loadError, t) : t('Connection lost. Remote terminals can continue running.')}</Notice>
        <button onClick={refresh}>{t('Retry')}</button></div>}
      {connected && loadError != null && <Notice error>{errorMessage(loadError, t)}</Notice>}
      {actionError != null && <Notice error>{errorMessage(actionError, t)}</Notice>}

      <div className="content" hidden={destination !== 'Workspace'}>
        <section aria-labelledby="host-heading">
          <h2 id="host-heading">{t('Development host')}</h2>
          {host ? <div className="host-ledger">
            <div className="host-symbol"><Icon name="Resources" /></div>
            <div className="host-name"><strong>{host.name === 'Local host' ? t('Local host') : host.name}</strong><span>{host.platform} · {host.architecture}</span></div>
            <WorkspaceLink name="Resources" />
          </div> : <Notice>{t(connected ? 'Reading host information…' : 'Host information is unavailable.')}</Notice>}
        </section>
        <ProjectWorkspace csrf={boot.csrf} visible={destination === 'Workspace'} online={connected}
          terminalAvailable={!!host?.capabilities.terminal} shells={shells} onCreateTerminal={startCreate}
          onOpenTerminal={select} onExpired={bootstrap} />
        <section aria-labelledby="recent-heading">
          <div className="section-title"><h2 id="recent-heading">{t('Active terminals')}</h2><WorkspaceLink name="Sessions" /></div>
          <ShellRows shells={shells} selected={selected?.id} pick={select} online={connected} />
        </section>
      </div>

      <section aria-label={t('Terminal sessions')} className={`session-layout${selected ? ' has-terminal' : ''}`} hidden={destination !== 'Sessions'}>
        <div className="session-list">
          <h2>{t('Terminals')}</h2>
          <ShellRows shells={shells} selected={selected?.id} pick={select} online={connected} />
        </div>
        <div className="terminal-space">
          {creating && destination === 'Sessions' && <form key={draftProject?.id ?? 'home'} className="create-form" onSubmit={create}>
            {draftProject && <input type="hidden" name="projectId" value={draftProject.id} />}
            <label>{t('Terminal name')}<input name="name" maxLength={64} required autoComplete="off"
              defaultValue={draftProject ? draftProject.name.slice(0, 64) : t('Shell')} /></label>
            <div><button type="button" onClick={() => setCreating(false)}>{t('Cancel')}</button>
              <button className="primary" disabled={busy || !connected}>{t(busy ? 'Starting…' : 'Start terminal')}</button></div>
          </form>}
          {selected ? <Suspense fallback={<Notice>{t('Loading terminal…')}</Notice>}>
            <TerminalWorkspace key={selected.id} shell={selected} theme={effectiveTheme} online={connected} screenReader={screenReader}
              visible={destination === 'Sessions'} onExit={() => { setSelected(undefined); setExpanded(false); }}
              onSocketClose={refresh} expanded={expanded} toggleExpanded={() => setExpanded(value => !value)}
              canEnd={!busy && connected} onEnd={() => confirm.current?.showModal()} />
          </Suspense> : !creating && <div className="terminal-empty"><Icon name="Sessions" /><h2>{t('No terminal open')}</h2>
            <p>{t('Select a session or start a shell on your host.')}</p></div>}
        </div>
      </section>

      {destination === 'Resources' && <div className="content">
        <section><h2>{t('Host details')}</h2>
          {host ? <dl className="details">
            <div><dt>{t('Hostname')}</dt><dd className="mono">{host.name === 'Local host' ? t('Local host') : host.name}</dd></div>
            <div><dt>{t('Platform')}</dt><dd>{host.platform} / {host.architecture}</dd></div>
            <div><dt>{t('Connection')}</dt><dd><Status online={connected} /></dd></div>
          </dl> : <Notice>{t(connected ? 'Reading host details…' : 'Host details are unavailable.')}</Notice>}
        </section>
        {host && <section><h2>{t('Host capabilities')}</h2><dl className="details">
          {Object.entries(capabilityLabels).map(([key, label]) => <div key={key}><dt>{key === 'terminal' ? t('Persistent terminal') : label}</dt>
            <dd>{t(host.capabilities[key] ? 'Available' : 'Not detected')}</dd></div>)}
        </dl></section>}
      </div>}

      {destination === 'Settings' && <div className="content">
        <section><h2>{t('Connection')}</h2><dl className="details">
          <div><dt>{t('Server origin')}</dt><dd className="mono">{location.origin}</dd></div>
          <div><dt>{t('Transport')}</dt><dd>{location.protocol === 'https:' ? 'HTTPS' : t('Loopback HTTP')}</dd></div>
        </dl></section>
        <section><h2>{t('Preferences')}</h2>
          <LanguagePicker className="preference" />
          <label className="preference">{t('Appearance')}<select value={theme} onChange={event => chooseTheme(event.target.value as Theme)}>
            <option value="system">{t('System')}</option><option value="dark">{t('Graphite dark')}</option><option value="light">{t('Light')}</option>
          </select></label>
          <label className="preference">{t('Terminal screen reader mode')}<input type="checkbox" checked={screenReader}
            onChange={event => {
              const active = event.target.checked;
              setScreenReader(active);
              try { localStorage.setItem('relay-terminal-screen-reader', String(active)); } catch { /* Tab-only setting. */ }
            }} /></label>
        </section>
        <section><h2>{t('Security')}</h2><p className="muted">{t('Signing out closes this browser’s terminal connections. Your remote shells keep running.')}</p>
          <button disabled={busy || !connected} onClick={() => void act(async () => {
            await change('logout', boot.csrf);
            setSelected(undefined);
            await bootstrap();
          })}>{t('Sign out')}</button>
        </section>
      </div>}
    </main>
    <dialog ref={confirm} aria-labelledby="confirm-title">
      <h2 id="confirm-title">{t('End terminal?')}</h2>
      <p>{t('Ending {name} stops its shell and foreground work.').replace('{name}', () => selected?.name ?? '')}</p>
      <div className="dialog-actions">
        <form method="dialog"><button autoFocus>{t('Cancel')}</button></form>
        <button className="danger" onClick={terminate}>{t('End terminal')}</button>
      </div>
    </dialog>
  </div>;
}

function ShellRows({ shells, selected, pick, online }: {
  shells: Shell[] | undefined;
  selected: string | undefined;
  pick: (shell: Shell) => void;
  online: boolean;
}) {
  const { language, t } = useLanguage();
  if (!shells) return <Notice>{t(online ? 'Reading terminals…' : 'Session list unavailable.')}</Notice>;
  if (!shells.length) return <p className="empty-row">{t('No running terminals.')}</p>;
  return <ul className="shell-rows">{shells.map(shell => <li key={shell.id}>
    <button className="shell-row" aria-current={selected === shell.id ? 'true' : undefined} onClick={() => pick(shell)}>
      <Icon name="Sessions" /><span><strong>{shell.name}</strong>
        <time dateTime={shell.createdAt}>{time[language].format(new Date(shell.createdAt))}</time></span><span aria-hidden="true">›</span>
    </button>
  </li>)}</ul>;
}
