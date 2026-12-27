import { FitAddon } from '@xterm/addon-fit';
import { Terminal } from '@xterm/xterm';
import type { ITheme } from '@xterm/xterm';
import { useEffect, useRef, useState } from 'react';
import type { Shell } from './api';
import { useLanguage } from './language';
import type { Message } from './language';
import '@xterm/xterm/css/xterm.css';

type Connection = 'Connecting' | 'Connected' | 'Disconnecting' | 'Disconnected';
type TerminalLink = {
  terminal: Terminal;
  connect: () => void;
  disconnect: () => void;
  availability: (available: boolean) => void;
  sendInput: (data: string) => void;
};
const themes: Record<'light' | 'dark', ITheme> = {
  dark: { background: '#121416', foreground: '#e8eeed', cursor: '#86d5c0', selectionBackground: '#41655e' },
  light: {
    background: '#ffffff', foreground: '#202624', cursor: '#176451', selectionBackground: '#c0e0d6',
    black: '#212623', red: '#a12528', green: '#2c5e33', yellow: '#735408', blue: '#244785',
    magenta: '#803784', cyan: '#14636c', white: '#616963', brightBlack: '#626b65',
    brightRed: '#a82325', brightGreen: '#2a6835', brightYellow: '#796008', brightBlue: '#2e5298',
    brightMagenta: '#7d3987', brightCyan: '#176573', brightWhite: '#303831',
  },
};
const keys = [
  { label: 'Esc', name: 'Escape', sequence: '\x1b' },
  { label: 'Tab', name: 'Send Tab', sequence: '\t' },
  { label: '←', name: 'Left arrow', sequence: '\x1b[D' },
  { label: '↑', name: 'Up arrow', sequence: '\x1b[A' },
  { label: '↓', name: 'Down arrow', sequence: '\x1b[B' },
  { label: '→', name: 'Right arrow', sequence: '\x1b[C' },
] as const;

type Props = {
  shell: Shell;
  theme: 'light' | 'dark';
  screenReader: boolean;
  online: boolean;
  visible: boolean;
  onExit: () => void;
  onSocketClose: () => void;
  expanded: boolean;
  toggleExpanded: () => void;
  canEnd: boolean;
  onEnd: () => void;
};

export default function TerminalWorkspace({
  shell, theme, screenReader, online, visible, onExit, onSocketClose, expanded, toggleExpanded, onEnd, canEnd,
}: Props) {
  const { t } = useLanguage();
  const viewport = useRef<HTMLDivElement>(null);
  const link = useRef<TerminalLink | null>(null);
  const ctrlRef = useRef(false);
  const [ctrl, setCtrl] = useState(false);
  const [connection, setConnection] = useState<Connection>('Connecting');
  const [note, setNote] = useState<Message | null>(null);

  useEffect(() => {
    if (!viewport.current) return;
    const surface: HTMLDivElement = viewport.current;
    const terminal = new Terminal({
      allowProposedApi: false,
      cursorBlink: false, scrollback: 3000,
      fontFamily: 'ui-monospace, SFMono-Regular, Menlo, Consolas, monospace', fontSize: 13,
      lineHeight: 1.15,
    });
    const fit = new FitAddon();
    terminal.loadAddon(fit);
    terminal.open(surface);
    let socket: WebSocket | undefined;
    let lastActivity = 0;
    let manual = false;
    let userDetached = false;
    let allowed = false;
    let timer: number | undefined;
    let animation = 0;
    const encoder = new TextEncoder();

    function send(frame: Uint8Array) {
      if (socket?.readyState !== WebSocket.OPEN) return;
      if (socket.bufferedAmount + frame.byteLength > 32_768) {
        setNote('Terminal input is backed up. Wait for the connection to recover.');
        return;
      }
      socket.send(frame);
    }

    function sendInput(data: string) {
      const bytes = encoder.encode(data);
      if (bytes.length > 24_576) {
        setNote('Paste up to 24 KB at a time.');
        return;
      }
      for (let position = 0; position < bytes.length; position += 4096) {
        const chunk = bytes.subarray(position, position + 4096);
        const frame = new Uint8Array(chunk.length + 1);
        frame.set(chunk, 1);
        send(frame);
      }
    }

    function resize() {
      if (surface.clientWidth === 0 || surface.clientHeight === 0) return;
      const proposed = fit.proposeDimensions();
      if (!proposed) return;
      const columns = Math.max(2, Math.min(500, proposed.cols));
      const rows = Math.max(2, Math.min(250, proposed.rows));
      terminal.resize(columns, rows);
    }

    function close() {
      window.clearTimeout(timer);
      const current = socket;
      socket = undefined;
      current?.close();
    }

    function connect() {
      if (socket || !allowed || surface.clientWidth === 0) return;
      manual = false;
      resize();
      const url = new URL('/ws/terminal', location.origin);
      url.protocol = location.protocol === 'https:' ? 'wss:' : 'ws:';
      url.search = new URLSearchParams({ id: shell.id, cols: String(terminal.cols), rows: String(terminal.rows) }).toString();
      const next = new WebSocket(url);
      socket = next;
      next.binaryType = 'arraybuffer';
      lastActivity = Date.now();
      setConnection('Connecting');
      setNote(null);
      timer = window.setTimeout(() => {
        if (socket === next && next.readyState === WebSocket.CONNECTING) next.close();
      }, 8_000);
      next.onopen = () => {
        if (socket !== next) return;
        window.clearTimeout(timer);
        terminal.write('\x1bc');
        setConnection('Connected');
      };
      next.onmessage = event => {
        if (socket !== next) return;
        lastActivity = Date.now();
        if (event.data === 'alive') return;
        if (!(event.data instanceof ArrayBuffer)) { next.close(1000); return; }
        terminal.write(new Uint8Array(event.data), () => {
          if (socket === next) send(new Uint8Array([2]));
        });
      };
      next.onclose = event => {
        if (socket !== next) return;
        window.clearTimeout(timer);
        socket = undefined;
        manual = true;
        setConnection('Disconnected');
        setNote(userDetached ? 'Shell left running on the host.' : event.code === 1008 ? 'Your sign-in expired.' :
          event.code === 1006 ? 'Could not attach. Check connectivity or close another terminal view.' :
          'Reconnect to redraw the running shell.');
        onSocketClose();
      };
    }

    link.current = {
      terminal,
      connect: () => { userDetached = false; connect(); },
      disconnect: () => {
        userDetached = true;
        manual = true;
        if (socket) {
          setConnection('Disconnecting');
          socket.close();
        }
      },
      availability: available => {
        const restored = available && !allowed;
        allowed = available;
        if (!available && !userDetached) {
          close();
          setConnection('Disconnected');
          setNote('Connection lost. The shell can keep running.');
        } else if (available && !userDetached && (restored || !manual)) {
          connect();
        }
      },
      sendInput,
    };

    const onData = terminal.onData(data => {
      if (ctrlRef.current) {
        ctrlRef.current = false;
        setCtrl(false);
        if (data.length === 1 && /^[a-z@[\]\\^_]$/i.test(data)) data = String.fromCharCode(data.toUpperCase().charCodeAt(0) & 31);
      }
      sendInput(data);
    });
    const onResize = terminal.onResize(({ cols, rows }) => {
      const frame = new Uint8Array(5);
      const dimensions = new DataView(frame.buffer);
      frame[0] = 1;
      dimensions.setUint16(1, cols);
      dimensions.setUint16(3, rows);
      send(frame);
    });
    const observer = new ResizeObserver(() => {
      cancelAnimationFrame(animation);
      animation = requestAnimationFrame(resize);
    });
    observer.observe(surface);
    const heartbeat = window.setInterval(() => {
      if (socket?.readyState !== WebSocket.OPEN) return;
      if (Date.now() - lastActivity > 35_000) socket.close();
      else send(new Uint8Array([3]));
    }, 15_000);

    return () => {
      link.current = null;
      close();
      window.clearInterval(heartbeat);
      cancelAnimationFrame(animation);
      observer.disconnect();
      onResize.dispose();
      onData.dispose();
      terminal.dispose();
    };
  }, [shell.id, onSocketClose]);

  useEffect(() => { link.current?.availability(online); }, [online, visible]);
  useEffect(() => {
    if (link.current) link.current.terminal.options.theme = themes[theme];
  }, [theme]);
  useEffect(() => {
    if (link.current) link.current.terminal.options.screenReaderMode = screenReader;
  }, [screenReader]);
  useEffect(() => {
    link.current?.terminal.textarea?.setAttribute('aria-label', t('Terminal input'));
  }, [t, shell.id, onSocketClose]);

  async function clipboard(action: 'copy' | 'paste') {
    const active = link.current;
    if (!active) return;
    try {
      if (action === 'copy') {
        const selection = active.terminal.getSelection();
        if (!selection) { setNote('Select terminal text to copy.'); return; }
        await navigator.clipboard.writeText(selection);
        setNote('Selection copied.');
      } else {
        const text = await navigator.clipboard.readText();
        if (link.current !== active) return;
        active.terminal.paste(text);
        active.terminal.focus();
      }
    } catch {
      setNote('Use your keyboard or system clipboard menu.');
    }
  }

  return <div className="terminal-workspace">
    <div className="terminal-header">
      <button onClick={onExit} className="terminal-back" aria-label={t('Back to terminals')}>←</button>
      <div className="terminal-title"><h2>{shell.name}</h2><span role="status" data-state={connection}>{t(connection)}</span></div>
      <div className="terminal-actions">
        {connection === 'Connected' ?
          <button onClick={() => link.current?.disconnect()}>{t('Disconnect')}</button> :
          <button disabled={!online || connection !== 'Disconnected'} onClick={() => link.current?.connect()}>{t('Reconnect')}</button>}
        <button className="icon-button" onClick={toggleExpanded} aria-label={t(expanded ? 'Exit full screen' : 'Full screen')}>
          <svg width="16" height="16" viewBox="0 0 16 16" aria-hidden="true" fill="none" stroke="currentColor"
            strokeLinecap="round" strokeLinejoin="round">
            <path d={expanded ? 'M2 5h3V2m9 3h-3V2M2 11h3v3m9-3h-3v3' : 'M2 6V2h4m4 0h4v4M2 10v4h4m4 0h4v-4'} />
          </svg>
        </button>
        <button className="icon-button" disabled={!canEnd} onClick={onEnd} aria-label={t('End terminal')}>×</button>
      </div>
    </div>
    <div className="terminal-screen"><div className="terminal-viewport" ref={viewport} /></div>
    {note && <p className="terminal-note" role="status">{t(note)}</p>}
    <div className="terminal-keys" aria-label={t('Terminal controls')} role="group">
      <button type="button" aria-pressed={ctrl} disabled={connection !== 'Connected'}
        onPointerDown={event => event.preventDefault()} onClick={() => {
          ctrlRef.current = !ctrlRef.current;
          setCtrl(ctrlRef.current);
          link.current?.terminal.focus();
        }}>Ctrl</button>
      {keys.map(key => <button key={key.name} type="button" disabled={connection !== 'Connected'}
        aria-label={t(key.name)} onPointerDown={event => event.preventDefault()} onClick={() => {
          const active = link.current;
          if (!active) return;
          const sequence = active.terminal.modes.applicationCursorKeysMode
            ? key.sequence.replace(/^\x1b\[/, '\x1bO') : key.sequence;
          active.sendInput(sequence);
          active.terminal.focus();
        }}>{key.label}</button>)}
      <button type="button" onClick={() => void clipboard('copy')}>{t('Copy')}</button>
      <button type="button" disabled={connection !== 'Connected'} onClick={() => void clipboard('paste')}>{t('Paste')}</button>
    </div>
  </div>;
}
