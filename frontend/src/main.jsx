import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import './styles/index.css';
import App from './app/App.jsx';

document.addEventListener(
  'wheel',
  (event) => {
    const active = document.activeElement;
    if (
      active instanceof HTMLInputElement &&
      active.type === 'number' &&
      event.target === active
    ) {
      active.blur();
    }
  },
  { passive: true, capture: true },
);

createRoot(document.getElementById('root')).render(<StrictMode>
    <App />
  </StrictMode>);
