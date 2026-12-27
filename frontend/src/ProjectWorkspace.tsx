import { useEffect, useRef, useState } from 'react';
import type { FormEvent } from 'react';
import { api, change, RequestError } from './api';
import type { Shell } from './api';
import { errorMessage, useLanguage } from './language';

export type Project = { id: string; name: string; path: string };
type ChangedFile = { path: string; code: string };
type GitStatus = { branch: string; files: ChangedFile[]; truncated: boolean };
type Diff = { text: string; truncated: boolean };

type Props = {
  csrf: string;
  visible: boolean;
  online: boolean;
  terminalAvailable: boolean;
  shells: Shell[] | undefined;
  onCreateTerminal: (project: Project) => void;
  onOpenTerminal: (shell: Shell) => void;
  onExpired: () => Promise<void>;
};

export function ProjectWorkspace({
  csrf, visible, online, terminalAvailable, shells, onCreateTerminal, onOpenTerminal, onExpired,
}: Props) {
  const { t } = useLanguage();
  const [projects, setProjects] = useState<Project[]>();
  const [projectId, setProjectId] = useState<string>();
  const [adding, setAdding] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const [revision, setRevision] = useState(0);
  const dialog = useRef<HTMLDialogElement>(null);
  const project = projects?.find(entry => entry.id === projectId);

  useEffect(() => {
    if (!online || !visible) return;
    const request = new AbortController();
    void api<Project[]>('projects', { signal: request.signal }).then(entries => {
      if (request.signal.aborted) return;
      setProjects(entries);
      setProjectId(current => entries.some(entry => entry.id === current) ? current : entries[0]?.id);
    }).catch(failure => {
      if (request.signal.aborted) return;
      if (failure instanceof RequestError && failure.status === 401) void onExpired();
      else setError(failure);
    });
    return () => request.abort();
  }, [online, visible, onExpired]);

  async function mutate(operation: () => Promise<void>) {
    setError(null);
    setBusy(true);
    try { await operation(); }
    catch (failure) {
      if (failure instanceof RequestError && failure.status === 401) void onExpired();
      else setError(failure);
    } finally { setBusy(false); }
  }

  function add(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const fields = new FormData(event.currentTarget);
    void mutate(async () => {
      const saved = await change<Project>('projects', csrf, fields);
      setProjects(current => [...(current ?? []), saved]);
      setProjectId(saved.id);
      setAdding(false);
    });
  }

  function remove() {
    if (!project) return;
    dialog.current?.close();
    void mutate(async () => {
      await change(`projects/${project.id}?confirm=true`, csrf, undefined, 'DELETE');
      const remaining = projects?.filter(entry => entry.id !== project.id) ?? [];
      setProjects(remaining);
      setProjectId(remaining[0]?.id);
    });
  }

  return <section className="projects" aria-labelledby="projects-heading" hidden={!visible}>
    <div className="section-title">
      <h2 id="projects-heading">{t('Projects')}</h2>
      <button type="button" disabled={!online || busy || !projects} aria-expanded={adding}
        onClick={() => { setError(null); setAdding(value => !value); }}>{t(adding ? 'Cancel' : 'Add project')}</button>
    </div>
    {adding && <form className="project-form" onSubmit={add}>
      <label>{t('Repository path')}
        <input name="path" autoComplete="off" autoCapitalize="none" spellCheck={false}
          aria-describedby="project-path-help" required maxLength={1024} />
      </label>
      <p className="hint" id="project-path-help">{t('Enter an absolute path or a path relative to the server’s project directory (your home folder by default).')}</p>
      <button className="primary" disabled={!online || busy}>{t('Save project')}</button>
    </form>}
    {error != null && <p className="notice error" role="alert">{errorMessage(error, t)}</p>}
    {!projects && error == null && <p className="empty-row" role="status">{t(online ? 'Loading projects…' : 'Projects are unavailable offline.')}</p>}
    {projects?.length === 0 && <p className="empty-row">{t('No saved projects.')}</p>}
    {project && <div className="project-board">
      <label className="project-picker">{t('Project')}
        <select value={project.id} onChange={event => {
          setError(null);
          setProjectId(event.target.value);
        }}>
          {projects?.map(entry => <option key={entry.id} value={entry.id}>{entry.name}
            {projects.filter(other => other.name === entry.name).length > 1 ? ` · ${entry.path}` : ''}</option>)}
        </select>
      </label>
      <div className="project-actions">
        <button className="primary" disabled={!online || !terminalAvailable} onClick={() => onCreateTerminal(project)}>{t('Open project terminal')}</button>
        <button disabled={!online} onClick={() => setRevision(value => value + 1)}>{t('Refresh Git')}</button>
        <button disabled={!online || busy} onClick={() => dialog.current?.showModal()}>{t('Remove project')}</button>
      </div>
      <GitPanel key={project.id} project={project} enabled={visible && online} revision={revision} onExpired={onExpired} />
      <section className="project-sessions" aria-label={t('Project terminals')}>
        <h3>{t('Project terminals')}</h3>
        {shells?.some(shell => shell.projectId === project.id) ? <ul>
          {shells.filter(shell => shell.projectId === project.id).map(shell => <li key={shell.id}>
            <button type="button" onClick={() => onOpenTerminal(shell)}>{shell.name}</button>
          </li>)}
        </ul> : <p className="muted">{t('No running terminals.')}</p>}
      </section>
    </div>}
    <dialog ref={dialog} aria-labelledby="remove-project-title">
      <h2 id="remove-project-title">{t('Remove project?')}</h2>
      <p>{t('Only the shortcut is removed. Files and running terminals are preserved.')}</p>
      <div className="dialog-actions">
        <form method="dialog"><button autoFocus>{t('Cancel')}</button></form>
        <button type="button" className="danger" onClick={remove}>{t('Remove project')}</button>
      </div>
    </dialog>
  </section>;
}

function GitPanel({ project, enabled, revision, onExpired }: {
  project: Project; enabled: boolean; revision: number; onExpired: () => Promise<void>;
}) {
  const { t } = useLanguage();
  const [status, setStatus] = useState<GitStatus>();
  const [filter, setFilter] = useState('');
  const [path, setPath] = useState('');
  const [staged, setStaged] = useState(false);
  const [diff, setDiff] = useState<Diff>();
  const [statusError, setStatusError] = useState<unknown>(null);
  const [diffError, setDiffError] = useState<unknown>(null);
  const endpoint = `projects/${project.id}`;
  const file = status?.files.find(entry => entry.path === path);
  const canDiff = file !== undefined && file.code !== '??';

  useEffect(() => {
    if (!enabled) return;
    const request = new AbortController();
    setStatusError(null);
    void api<GitStatus>(`${endpoint}/status`, { signal: request.signal }).then(value => {
      if (request.signal.aborted) return;
      setStatus(value);
      setPath(current => value.files.some(entry => entry.path === current) ? current : '');
    }).catch(failure => {
      if (request.signal.aborted) return;
      if (failure instanceof RequestError && failure.status === 401) void onExpired();
      else setStatusError(failure);
    });
    return () => request.abort();
  }, [enabled, endpoint, revision, onExpired]);

  useEffect(() => {
    setDiff(undefined);
    setDiffError(null);
    if (!enabled || !canDiff) return;
    const request = new AbortController();
    const query = new URLSearchParams({ path, staged: String(staged) });
    void api<Diff>(`${endpoint}/diff?${query}`, { signal: request.signal }).then(value => {
      if (!request.signal.aborted) setDiff(value);
    }).catch(failure => {
      if (request.signal.aborted) return;
      if (failure instanceof RequestError && failure.status === 401) void onExpired();
      else setDiffError(failure);
    });
    return () => request.abort();
  }, [enabled, endpoint, revision, path, staged, canDiff, onExpired]);

  const files = status?.files.filter(entry => entry.path.toLowerCase().includes(filter.toLowerCase()));
  return <section className="git-panel" aria-label={t('Git changes')}>
    <div className="git-summary">
      <h3>{t('Git changes')}</h3>
      {status && <span className="git-branch"><span aria-hidden="true">⌁ </span><span>{status.branch || t('Detached HEAD')}</span></span>}
    </div>
    {!enabled && <p className="notice">{t('Git preview is unavailable offline.')}</p>}
    {statusError != null && <p className="notice error" role="alert">{errorMessage(statusError, t)}</p>}
    {enabled && !status && statusError == null && <p className="notice" role="status">{t('Reading Git status…')}</p>}
    {status?.truncated && <p className="notice">{t('Preview shortened because it exceeds the display limit.')}</p>}
    {status?.files.length === 0 && <p className="empty-row">{t('No Git changes.')}</p>}
    {!!status?.files.length && <div className="git-layout">
      <div className="git-files">
        <label>{t('Filter files')}<input type="search" value={filter} onChange={event => setFilter(event.target.value)} /></label>
        <ul>{files?.map(entry => <li key={entry.path}>
          <button type="button" aria-pressed={path === entry.path} onClick={() => {
            setPath(entry.path);
            setStaged(entry.code[0] !== ' ' && entry.code[1] === ' ');
          }}><code>{entry.code.trim()}</code><span>{entry.path}</span></button>
        </li>)}</ul>
        {files?.length === 0 && <p className="notice">{t('No files match your filter.')}</p>}
      </div>
      <div className="git-preview">
        {!file && <p className="notice">{t('Select a file to see its changes.')}</p>}
        {file && <div className="git-file-title">{file.path}</div>}
        {file?.code === '??' && <p className="notice">{t('This file is not tracked by Git yet.')}</p>}
        {canDiff && <div className="git-modes" role="group" aria-label={t('Diff source')}>
          <button type="button" aria-pressed={!staged} onClick={() => setStaged(false)}>{t('Working tree')}</button>
          <button type="button" aria-pressed={staged} onClick={() => setStaged(true)}>{t('Staged')}</button>
        </div>}
        {diffError != null && <p className="notice error" role="alert">{errorMessage(diffError, t)}</p>}
        {enabled && canDiff && !diff && diffError == null && <p className="notice" role="status">{t('Reading diff…')}</p>}
        {diff && <DiffView diff={diff} />}
      </div>
    </div>}
  </section>;
}

function DiffView({ diff }: { diff: Diff }) {
  const { t } = useLanguage();
  if (!diff.text) return <p className="notice">{t('No changes in this view.')}</p>;
  const text = diff.text.endsWith('\n') ? diff.text.slice(0, -1) : diff.text;
  const lines = text.split('\n', 1601);
  return <>
    <pre className="git-diff" tabIndex={0} aria-label={t('Git diff')}>{lines.slice(0, 1600).map((line, index) =>
      <span key={index} data-marker={line[0]}>{line || ' '}</span>)}</pre>
    {(diff.truncated || lines.length > 1600) && <p className="notice">{t('Preview shortened because it exceeds the display limit.')}</p>}
  </>;
}
