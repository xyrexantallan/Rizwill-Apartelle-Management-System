import { Suspense, createContext, useContext, useEffect, useState } from 'react';
import { Link, NavLink, Outlet, useLocation } from 'react-router-dom';
import { AlertCircle, Banknote, BedDouble, CheckSquare, ClipboardCheck, FileText, History, LayoutDashboard, LogOut, Menu, Receipt, Settings, ShieldBan, UserCircle, Users, Wrench, } from 'lucide-react';
import { useAuth } from '../context/useAuth';
import { getTodayPhDisplay, getTodayPhIso } from '../utils/format';
import { LoadingState } from './LoadingState';
import { ModalDialog } from './ModalDialog';
const AppLayoutContext = createContext(false);
const NAV_GROUPS = [
    {
        heading: 'Overview',
        items: [
            { to: '/dashboard', label: 'Dashboard', Icon: LayoutDashboard, end: true },
        ],
    },
    {
        heading: 'Rooms and tenants',
        items: [
            { to: '/rooms', label: 'Rooms', Icon: BedDouble },
            { to: '/tenants', label: 'Tenants', Icon: Users },
        ],
    },
    {
        heading: 'Billing and payments',
        items: [
            { to: '/billing', label: 'Billing', Icon: FileText, end: true },
            { to: '/billing/overdue', label: 'Overdue bills', Icon: AlertCircle },
            { to: '/payments', label: 'Payments', Icon: Receipt },
        ],
    },
    {
        heading: 'Repairs',
        items: [
            { to: '/repairs', label: 'Repair requests', Icon: Wrench, end: true },
            {
                to: '/repairs/approvals',
                label: 'Repair approvals',
                Icon: CheckSquare,
                landlordOnly: true,
            },
        ],
    },
    {
        heading: 'Visitors',
        items: [
            { to: '/visitors', label: 'Visitor log', Icon: ClipboardCheck },
            { to: '/blocklist', label: 'Blocklist', Icon: ShieldBan },
        ],
    },
    {
        heading: 'Administration',
        landlordOnly: true,
        items: [
            { to: '/users', label: 'User management', Icon: Users, landlordOnly: true },
            { to: '/audit', label: 'Audit trail', Icon: History, landlordOnly: true },
            { to: '/settings', label: 'Settings', Icon: Settings, landlordOnly: true },
        ],
    },
];
function ShellChrome({ children }) {
    const { user, isLandlord, logout } = useAuth();
    const location = useLocation();
    const routeKey = `${location.pathname}${location.search}`;
    const [moreOpenedAt, setMoreOpenedAt] = useState(null);
    const moreOpen = moreOpenedAt === routeKey;
    // Reset the main page viewport to the top on navigation while keeping
    // the persistent desktop sidebar's own scroll position intact.
    useEffect(() => {
        window.scrollTo({ top: 0, left: 0, behavior: 'instant' });
    }, [location.pathname]);
    const visibleGroups = NAV_GROUPS.filter((g) => !g.landlordOnly || isLandlord).map((g) => ({
        ...g,
        items: g.items.filter((item) => !item.landlordOnly || isLandlord),
    }));
    const handleLogout = async () => {
        setMoreOpenedAt(null);
        await logout();
    };
    return (<div className="app-layout">
      <a href="#main-content" className="skip-link visually-hidden">
        Skip to main content
      </a>

      {/* Desktop Left Sidebar — stays mounted across routes inside AppLayout */}
      <aside className="app-sidebar">
        <Link to="/dashboard" className="sidebar-brand">
          <span className="sidebar-brand-mark" aria-hidden="true">
            <span className="sidebar-brand-hole"/>
            <span>RA</span>
          </span>
          <span className="sidebar-brand-title">Rizwill Apartelle</span>
        </Link>

        <nav className="sidebar-nav" aria-label="Primary">
          {visibleGroups.map((group) => (<div key={group.heading} className="sidebar-group">
              <div className="sidebar-group-heading">{group.heading}</div>
              <ul className="sidebar-list">
                {group.items.map(({ to, label, Icon, end }) => (<li key={to}>
                    <NavLink to={to} end={end} className="sidebar-link">
                      <Icon size={18} strokeWidth={1.9} aria-hidden="true"/>
                      <span>{label}</span>
                    </NavLink>
                  </li>))}
              </ul>
            </div>))}
        </nav>

        <div className="sidebar-footer">
          {user && (<div className="sidebar-user">
              <div className="sidebar-user-name">{user.fullName}</div>
              <div className="sidebar-user-role">
                {user.role === 'LANDLORD' ? 'Landlord' : 'Caretaker'}
              </div>
            </div>)}
          <NavLink to="/account" className="sidebar-link">
            <UserCircle size={18} strokeWidth={1.9} aria-hidden="true"/>
            <span>My account</span>
          </NavLink>
          <button type="button" className="sidebar-logout-btn" onClick={() => void handleLogout()}>
            <LogOut size={18} strokeWidth={1.9} aria-hidden="true"/>
            <span>Log out</span>
          </button>
        </div>
      </aside>

      {/* Main Ledger Paper Area */}
      <main className="app-main">{children}</main>

      {/* Mobile Bottom Tab Bar (< 768px) */}
      <nav className="app-bottom-nav" aria-label="Mobile quick">
        <NavLink to="/dashboard" end className="bottom-nav-item">
          <LayoutDashboard size={20} aria-hidden="true"/>
          <span>Dashboard</span>
        </NavLink>
        <NavLink to="/visitors" className="bottom-nav-item">
          <ClipboardCheck size={20} aria-hidden="true"/>
          <span>Visitors</span>
        </NavLink>
        <NavLink to="/payments" className="bottom-nav-item">
          <Banknote size={20} aria-hidden="true"/>
          <span>Payments</span>
        </NavLink>
        <NavLink to="/repairs" className="bottom-nav-item">
          <Wrench size={20} aria-hidden="true"/>
          <span>Repairs</span>
        </NavLink>
        <button type="button" className="bottom-nav-item" onClick={() => setMoreOpenedAt(routeKey)} aria-expanded={moreOpen}>
          <Menu size={20} aria-hidden="true"/>
          <span>More</span>
        </button>
      </nav>

      {/* Mobile More Sheet */}
      <ModalDialog open={moreOpen} onClose={() => setMoreOpenedAt(null)} title="More sections" description={user ? `${user.fullName} (${user.role === 'LANDLORD' ? 'Landlord' : 'Caretaker'})` : undefined} size="sm">
        <div className="more-drawer-list">
          <div className="more-drawer-group">
            <div className="more-drawer-heading">Rooms and tenants</div>
            <Link to="/rooms" className="more-drawer-link" onClick={() => setMoreOpenedAt(null)}>
              <BedDouble size={18} aria-hidden="true"/>
              <span>Rooms</span>
            </Link>
            <Link to="/tenants" className="more-drawer-link" onClick={() => setMoreOpenedAt(null)}>
              <Users size={18} aria-hidden="true"/>
              <span>Tenants</span>
            </Link>
          </div>

          <div className="more-drawer-group">
            <div className="more-drawer-heading">Billing</div>
            <Link to="/billing" className="more-drawer-link" onClick={() => setMoreOpenedAt(null)}>
              <FileText size={18} aria-hidden="true"/>
              <span>Billing</span>
            </Link>
            <Link to="/billing/overdue" className="more-drawer-link" onClick={() => setMoreOpenedAt(null)}>
              <AlertCircle size={18} aria-hidden="true"/>
              <span>Overdue bills</span>
            </Link>
          </div>

          {isLandlord && (<div className="more-drawer-group">
              <div className="more-drawer-heading">Repairs</div>
              <Link to="/repairs/approvals" className="more-drawer-link" onClick={() => setMoreOpenedAt(null)}>
                <CheckSquare size={18} aria-hidden="true"/>
                <span>Repair approvals</span>
              </Link>
            </div>)}

          <div className="more-drawer-group">
            <div className="more-drawer-heading">Visitors</div>
            <Link to="/blocklist" className="more-drawer-link" onClick={() => setMoreOpenedAt(null)}>
              <ShieldBan size={18} aria-hidden="true"/>
              <span>Blocklist</span>
            </Link>
          </div>

          {isLandlord && (<div className="more-drawer-group">
              <div className="more-drawer-heading">Administration</div>
              <Link to="/users" className="more-drawer-link" onClick={() => setMoreOpenedAt(null)}>
                <Users size={18} aria-hidden="true"/>
                <span>User management</span>
              </Link>
              <Link to="/audit" className="more-drawer-link" onClick={() => setMoreOpenedAt(null)}>
                <History size={18} aria-hidden="true"/>
                <span>Audit trail</span>
              </Link>
              <Link to="/settings" className="more-drawer-link" onClick={() => setMoreOpenedAt(null)}>
                <Settings size={18} aria-hidden="true"/>
                <span>Settings</span>
              </Link>
            </div>)}

          <div className="more-drawer-group">
            <div className="more-drawer-heading">Account</div>
            <Link to="/account" className="more-drawer-link" onClick={() => setMoreOpenedAt(null)}>
              <UserCircle size={18} aria-hidden="true"/>
              <span>My account</span>
            </Link>
            <button type="button" className="more-drawer-link more-drawer-link--danger" onClick={() => void handleLogout()}>
              <LogOut size={18} aria-hidden="true"/>
              <span>Log out</span>
            </button>
          </div>
        </div>
      </ModalDialog>
    </div>);
}
export function AppLayout() {
    return (<AppLayoutContext.Provider value={true}>
      <ShellChrome>
        <Suspense fallback={<div className="app-sheet"><LoadingState label="Loading page"/></div>}>
          <Outlet />
        </Suspense>
      </ShellChrome>
    </AppLayoutContext.Provider>);
}
export function AppShell({ title, subtitle, headerActions, children, }) {
    const insideLayout = useContext(AppLayoutContext);
    // Keep document title synchronized on route/view transitions (WCAG 2.4.2)
    useEffect(() => {
        document.title = `${title} | Rizwill Apartelle`;
    }, [title]);
    const todayDisplay = getTodayPhDisplay();
    const sheet = (<div className="app-sheet">
      <header className="sheet-header">
        <div className="sheet-header-title-group">
          <h1 id="main-content" tabIndex={-1} className="sheet-header-title">
            {title}
          </h1>
          {subtitle && <p className="sheet-header-subtitle">{subtitle}</p>}
        </div>

        <div className="sheet-header-meta">
          <time className="sheet-today-date" dateTime={getTodayPhIso()}>{todayDisplay}</time>
          {headerActions && <div className="sheet-header-actions">{headerActions}</div>}
        </div>
      </header>

      <div className="sheet-body">{children}</div>
    </div>);
    if (insideLayout) {
        return sheet;
    }
    return <ShellChrome>{sheet}</ShellChrome>;
}
