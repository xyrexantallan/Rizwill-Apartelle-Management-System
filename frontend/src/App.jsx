import { BrowserRouter, Route, Routes } from 'react-router-dom';
import { KeyTag } from './components';
export function App() {
    return (<BrowserRouter>
      <Routes>
        <Route path="*" element={<main className="auth-page">
              <div className="auth-sheet">
                <div className="auth-key-rack" aria-hidden="true">
                  <KeyTag roomNumber="101" status="OCCUPIED" size="sm"/>
                  <KeyTag roomNumber="102" status="AVAILABLE" size="sm"/>
                </div>
                <header className="auth-header">
                  <h1 className="auth-wordmark">Rizwill Apartelle</h1>
                  <p className="auth-subtitle">Project foundation initialized. Feature modules load incrementally.</p>
                </header>
              </div>
            </main>}/>
      </Routes>
    </BrowserRouter>);
}
export default App;
