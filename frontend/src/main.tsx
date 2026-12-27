import { createRoot } from 'react-dom/client';
import { App } from './App';
import './relay.css';

createRoot(document.getElementById('root')!).render(<App />);

if ('serviceWorker' in navigator && import.meta.env.PROD) {
  void navigator.serviceWorker.register('/sw.js').catch(() => {
    // The workspace can run in browsers that disallow service workers.
  });
}
