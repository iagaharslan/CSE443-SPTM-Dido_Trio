import { FormEvent, useEffect, useState } from "react";
import Icon from "./Icon";
import { Quadrant, Task } from "./TaskDrawer";
import { MissionState } from "./MissionsView";

export type UserProfile = {
  name: string;
  email: string;
  timezone: string;
  workStart: string;
  workEnd: string;
  dailyQ2GoalHours: number;
};

export type CalendarAccount = {
  id: string;
  provider: "Google" | "Apple" | "Outlook";
  email: string;
  connected: boolean;
  twoWaySync: boolean;
  syncFrequency: string;
  calendars: { id: string; name: string; enabled: boolean }[];
  lastSynced: string;
};

export type NotificationSettings = {
  defaultReminder: string;
  morningDigest: boolean;
  morningDigestTime: string;
  eveningShutdown: boolean;
  eveningShutdownTime: string;
  weeklyReviewReminder: boolean;
  weeklyReviewTime: string;
  soundEffects: boolean;
};

export type ProductivitySettings = {
  defaultQuadrant: Quadrant;
  showTwoMinPrompt: boolean;
  weekStart: "monday" | "sunday";
  showMissionCompass: boolean;
  language: "en" | "tr";
  theme: "light" | "dark";
  defaultTaskView: "list" | "matrix";
};

export const initialProfile: UserProfile = {
  name: "Alex Morgan",
  email: "alex.morgan@example.com",
  timezone: "GMT+1 (Europe/London)",
  workStart: "09:00",
  workEnd: "17:30",
  dailyQ2GoalHours: 4,
};

export const initialCalendarAccounts: CalendarAccount[] = [
  {
    id: "cal-google",
    provider: "Google",
    email: "alex.morgan@gmail.com",
    connected: true,
    twoWaySync: true,
    syncFrequency: "Instant (Push)",
    calendars: [
      { id: "g1", name: "Work & Strategy", enabled: true },
      { id: "g2", name: "Personal commitments", enabled: true },
    ],
    lastSynced: "Just now",
  },
  {
    id: "cal-apple",
    provider: "Apple",
    email: "alex.m@icloud.com",
    connected: true,
    twoWaySync: false,
    syncFrequency: "Every 15 minutes",
    calendars: [
      { id: "a1", name: "Family & Home", enabled: true },
      { id: "a2", name: "Health appointments", enabled: false },
    ],
    lastSynced: "12m ago",
  },
  {
    id: "cal-outlook",
    provider: "Outlook",
    email: "alex@enterprise.corp",
    connected: false,
    twoWaySync: true,
    syncFrequency: "Every 15 minutes",
    calendars: [
      { id: "o1", name: "Enterprise Calendar", enabled: true },
    ],
    lastSynced: "Never",
  },
];

export const initialNotifications: NotificationSettings = {
  defaultReminder: "15m",
  morningDigest: true,
  morningDigestTime: "08:30",
  eveningShutdown: true,
  eveningShutdownTime: "17:30",
  weeklyReviewReminder: true,
  weeklyReviewTime: "Friday 16:00",
  soundEffects: true,
};

export const initialProductivity: ProductivitySettings = {
  defaultQuadrant: "q2",
  showTwoMinPrompt: true,
  weekStart: "monday",
  showMissionCompass: true,
  language: "en",
  theme: "light",
  defaultTaskView: "list",
};

type Props = {
  isOpen: boolean;
  onClose: () => void;
  profile: UserProfile;
  setProfile: React.Dispatch<React.SetStateAction<UserProfile>>;
  calendars: CalendarAccount[];
  setCalendars: React.Dispatch<React.SetStateAction<CalendarAccount[]>>;
  notifications: NotificationSettings;
  setNotifications: React.Dispatch<React.SetStateAction<NotificationSettings>>;
  productivity: ProductivitySettings;
  setProductivity: React.Dispatch<React.SetStateAction<ProductivitySettings>>;
  tasks: Task[];
  mission: MissionState;
  onSignOut: () => void;
  notify: (title: string, message: string) => void;
  availableContexts?: string[];
  onAddContext?: (ctx: string) => void;
  onRenameContext?: (oldCtx: string, newCtx: string) => void;
  onDeleteContext?: (ctx: string) => void;
};

type Tab = "profile" | "calendars" | "notifications" | "system" | "data";

export default function SettingsModal({
  isOpen,
  onClose,
  profile,
  setProfile,
  calendars,
  setCalendars,
  notifications,
  setNotifications,
  productivity,
  setProductivity,
  tasks,
  mission,
  onSignOut,
  notify,
  availableContexts = [],
  onAddContext,
  onRenameContext,
  onDeleteContext,
}: Props) {
  const [activeTab, setActiveTab] = useState<Tab>("profile");
  const [syncingId, setSyncingId] = useState<string | null>(null);
  const [newCtxName, setNewCtxName] = useState("");
  const [editingCtx, setEditingCtx] = useState<string | null>(null);
  const [editingCtxValue, setEditingCtxValue] = useState("");

  useEffect(() => {
    function handleKey(e: KeyboardEvent) {
      if (e.key === "Escape") onClose();
    }
    if (isOpen) {
      window.addEventListener("keydown", handleKey);
      return () => window.removeEventListener("keydown", handleKey);
    }
  }, [isOpen, onClose]);

  if (!isOpen) return null;

  const handleSyncAccount = (accountId: string, providerName: string) => {
    setSyncingId(accountId);
    setTimeout(() => {
      setSyncingId(null);
      setCalendars((cur) =>
        cur.map((c) => (c.id === accountId ? { ...c, lastSynced: "Just now" } : c))
      );
      notify(`${providerName} Synced`, "All external calendars and agenda slots are synchronized.");
    }, 850);
  };

  const handleToggleConnect = (accountId: string) => {
    setCalendars((cur) =>
      cur.map((c) => {
        if (c.id === accountId) {
          const nextState = !c.connected;
          notify(
            nextState ? `${c.provider} connected` : `${c.provider} disconnected`,
            nextState ? `Sync active for ${c.email}` : "Calendar sync paused."
          );
          return { ...c, connected: nextState, lastSynced: nextState ? "Just now" : c.lastSynced };
        }
        return c;
      })
    );
  };

  const handleExportJSON = () => {
    const backupData = {
      profile,
      mission,
      productivity,
      notifications,
      calendars,
      tasks,
      exportedAt: new Date().toISOString(),
      version: "2.0.0",
    };
    const blob = new Blob([JSON.stringify(backupData, null, 2)], { type: "application/json" });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = `dido-trio-backup-${new Date().toISOString().slice(0, 10)}.json`;
    a.click();
    URL.revokeObjectURL(url);
    notify("Workspace Exported", "Complete JSON backup downloaded to your device.");
  };

  const handleExportCSV = () => {
    const headers = ["Title", "Quadrant", "Status", "Context", "Due Date", "Due Time", "Effort(m)", "Mission", "SubMission"];
    const rows = tasks.map((t) => [
      `"${t.title.replace(/"/g, '""')}"`,
      t.quadrant.toUpperCase(),
      t.status,
      t.context,
      t.dueDate,
      t.dueTime,
      t.effort,
      `"${t.mission.replace(/"/g, '""')}"`,
      `"${t.subMission.replace(/"/g, '""')}"`,
    ]);
    const csvContent = [headers.join(","), ...rows.map((r) => r.join(","))].join("\n");
    const blob = new Blob([csvContent], { type: "text/csv;charset=utf-8;" });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = `tasks-export-${new Date().toISOString().slice(0, 10)}.csv`;
    a.click();
    URL.revokeObjectURL(url);
    notify("Tasks CSV Exported", "Spreadsheet-ready CSV file downloaded.");
  };

  const isTr = productivity.language === "tr";

  return (
    <div className="overlay settings-overlay" onClick={onClose} role="dialog" aria-modal="true" aria-label={isTr ? "Ayarlar ve Tercihler" : "Settings and Preferences"}>
      <div className="settings-card" onClick={(e) => e.stopPropagation()}>
        {/* Settings Sidebar Nav */}
        <aside className="settings-nav">
          <div className="settings-nav-header">
            <span className="brand-mark">D</span>
            <div>
              <strong>{isTr ? "Ayarlar" : "Settings"}</strong>
              <small>{isTr ? "Sistem tercihleri" : "System preferences"}</small>
            </div>
          </div>

          <div className="settings-nav-list" role="tablist">
            <button
              type="button"
              role="tab"
              aria-selected={activeTab === "profile"}
              className={`settings-tab-btn ${activeTab === "profile" ? "active" : ""}`}
              onClick={() => setActiveTab("profile")}
            >
              <Icon name="user" size={16} />
              <span>{isTr ? "Profil ve Çalışma Alanı" : "Profile & Workspace"}</span>
            </button>

            <button
              type="button"
              role="tab"
              aria-selected={activeTab === "calendars"}
              className={`settings-tab-btn ${activeTab === "calendars" ? "active" : ""}`}
              onClick={() => setActiveTab("calendars")}
            >
              <Icon name="calendar" size={16} />
              <span>{isTr ? "Takvim Sağlayıcıları" : "Calendar Providers"}</span>
              {calendars.filter((c) => c.connected).length > 0 && (
                <em>{calendars.filter((c) => c.connected).length}</em>
              )}
            </button>

            <button
              type="button"
              role="tab"
              aria-selected={activeTab === "notifications"}
              className={`settings-tab-btn ${activeTab === "notifications" ? "active" : ""}`}
              onClick={() => setActiveTab("notifications")}
            >
              <Icon name="bell" size={16} />
              <span>{isTr ? "Bildirimler ve Hatırlatıcılar" : "Alerts & Reminders"}</span>
            </button>

            <button
              type="button"
              role="tab"
              aria-selected={activeTab === "system"}
              className={`settings-tab-btn ${activeTab === "system" ? "active" : ""}`}
              onClick={() => setActiveTab("system")}
            >
              <Icon name="settings" size={16} />
              <span>{isTr ? "Covey ve GTD Sistemi" : "Covey & GTD System"}</span>
            </button>

            <button
              type="button"
              role="tab"
              aria-selected={activeTab === "data"}
              className={`settings-tab-btn ${activeTab === "data" ? "active" : ""}`}
              onClick={() => setActiveTab("data")}
            >
              <Icon name="shield" size={16} />
              <span>{isTr ? "Veri ve Gizlilik" : "Data & Privacy"}</span>
            </button>
          </div>

          <div className="settings-nav-footer">
            <button type="button" className="settings-signout-btn" onClick={onSignOut}>
              <Icon name="logout" size={15} />
              <span>{isTr ? "Çıkış yap" : "Sign out"}</span>
            </button>
          </div>
        </aside>

        {/* Settings Main Content Area */}
        <section className="settings-content">
          <header className="settings-header">
            <div>
              <span className="eyebrow">
                {activeTab === "profile" && (isTr ? "Hesap ve Kimlik" : "Account & Identity")}
                {activeTab === "calendars" && (isTr ? "Çift Yönlü Entegrasyon" : "Two-Way Integration")}
                {activeTab === "notifications" && (isTr ? "Dikkat ve Odak" : "Attention & Focus")}
                {activeTab === "system" && (isTr ? "Verimlilik Kuralları" : "Productivity Rules")}
                {activeTab === "data" && (isTr ? "Güvenlik ve Dışa Aktarım" : "Security & Exports")}
              </span>
              <h2>
                {activeTab === "profile" && (isTr ? "Profil ve Çalışma Alanı" : "Profile & Workspace")}
                {activeTab === "calendars" && (isTr ? "Bağlı Takvimler" : "Connected Calendars")}
                {activeTab === "notifications" && (isTr ? "Bildirim Tercihleri" : "Notification Preferences")}
                {activeTab === "system" && (isTr ? "Verimlilik Motoru" : "Productivity Engine")}
                {activeTab === "data" && (isTr ? "Veri Taşınabilirliği ve Gizlilik" : "Data Portability & Privacy")}
              </h2>
            </div>
            <button type="button" className="icon-button close-settings" onClick={onClose} aria-label={isTr ? "Ayarları kapat" : "Close settings"}>
              <Icon name="x" size={18} />
            </button>
          </header>

          <div className="settings-body">
            {/* PROFILE TAB */}
            {activeTab === "profile" && (
              <div className="settings-section-stack">
                <div className="profile-identity-card">
                  <div className="profile-avatar-large">
                    {profile.name
                      .split(" ")
                      .map((n) => n[0])
                      .join("")
                      .toUpperCase()
                      .slice(0, 2) || "AM"}
                  </div>
                  <div className="profile-identity-info">
                    <strong>{profile.name}</strong>
                    <span>{profile.email}</span>
                    <small>Dido Trio Pro · Synced to private cloud</small>
                  </div>
                </div>

                <div className="settings-form-grid">
                  <label className="field">
                    <span>Full Name</span>
                    <input
                      value={profile.name}
                      onChange={(e) => setProfile((p) => ({ ...p, name: e.target.value }))}
                      placeholder="Your name"
                    />
                  </label>

                  <label className="field">
                    <span>Email Address</span>
                    <input
                      type="email"
                      value={profile.email}
                      onChange={(e) => setProfile((p) => ({ ...p, email: e.target.value }))}
                      placeholder="name@example.com"
                    />
                  </label>

                  <label className="field">
                    <span>Timezone</span>
                    <select
                      value={profile.timezone}
                      onChange={(e) => setProfile((p) => ({ ...p, timezone: e.target.value }))}
                    >
                      <option value="GMT+1 (Europe/London)">GMT+1 (Europe/London)</option>
                      <option value="GMT+2 (Europe/Berlin)">GMT+2 (Europe/Berlin)</option>
                      <option value="GMT-5 (US/Eastern)">GMT-5 (US/Eastern)</option>
                      <option value="GMT-8 (US/Pacific)">GMT-8 (US/Pacific)</option>
                      <option value="GMT+9 (Asia/Tokyo)">GMT+9 (Asia/Tokyo)</option>
                    </select>
                  </label>

                  <label className="field">
                    <span>Daily Q2 Focus Goal</span>
                    <div className="goal-input-wrap">
                      <input
                        type="number"
                        min="1"
                        max="12"
                        value={profile.dailyQ2GoalHours}
                        onChange={(e) =>
                          setProfile((p) => ({ ...p, dailyQ2GoalHours: Number(e.target.value) || 4 }))
                        }
                      />
                      <span>hours / day</span>
                    </div>
                  </label>

                  <label className="field">
                    <span>Workday Starts</span>
                    <input
                      type="time"
                      value={profile.workStart}
                      onChange={(e) => setProfile((p) => ({ ...p, workStart: e.target.value }))}
                    />
                  </label>

                  <label className="field">
                    <span>Workday Ends</span>
                    <input
                      type="time"
                      value={profile.workEnd}
                      onChange={(e) => setProfile((p) => ({ ...p, workEnd: e.target.value }))}
                    />
                  </label>
                </div>
              </div>
            )}

            {/* CALENDARS TAB */}
            {activeTab === "calendars" && (
              <div className="settings-section-stack">
                <div className="settings-callout">
                  <Icon name="calendar" size={18} />
                  <div>
                    <strong>Bidirectional Event Synchronization</strong>
                    <p>
                      Meetings appear directly on your daily agenda. Turning an event into a task links it
                      automatically to your Covey Matrix.
                    </p>
                  </div>
                </div>

                <div className="calendar-cards-list">
                  {calendars.map((account) => {
                    const isSyncing = syncingId === account.id;
                    return (
                      <article
                        key={account.id}
                        className={`provider-card ${account.connected ? "is-connected" : "is-disconnected"}`}
                      >
                        <div className="provider-header">
                          <div className="provider-brand">
                            <span className={`provider-logo ${account.provider.toLowerCase()}`}>
                              {account.provider === "Google" && "G"}
                              {account.provider === "Apple" && "A"}
                              {account.provider === "Outlook" && "O"}
                            </span>
                            <div>
                              <div className="provider-title-row">
                                <strong>{account.provider} Calendar</strong>
                                <span className={`connection-pill ${account.connected ? "active" : ""}`}>
                                  <i /> {account.connected ? "Connected" : "Disconnected"}
                                </span>
                              </div>
                              <small>{account.connected ? account.email : "Not paired"}</small>
                            </div>
                          </div>

                          <div className="provider-actions">
                            {account.connected ? (
                              <>
                                <button
                                  type="button"
                                  className={`secondary-button compact ${isSyncing ? "is-syncing" : ""}`}
                                  onClick={() => handleSyncAccount(account.id, account.provider)}
                                  disabled={isSyncing}
                                >
                                  <Icon name="refresh" size={13} />
                                  <span>{isSyncing ? "Syncing..." : "Sync now"}</span>
                                </button>
                                <button
                                  type="button"
                                  className="ghost-button compact danger"
                                  onClick={() => handleToggleConnect(account.id)}
                                >
                                  Disconnect
                                </button>
                              </>
                            ) : (
                              <button
                                type="button"
                                className="primary-button compact"
                                onClick={() => handleToggleConnect(account.id)}
                              >
                                Connect account
                              </button>
                            )}
                          </div>
                        </div>

                        {account.connected && (
                          <div className="provider-details">
                            <div className="provider-sync-settings">
                              <label className="toggle-label">
                                <input
                                  type="checkbox"
                                  checked={account.twoWaySync}
                                  onChange={(e) =>
                                    setCalendars((cur) =>
                                      cur.map((c) =>
                                        c.id === account.id ? { ...c, twoWaySync: e.target.checked } : c
                                      )
                                    )
                                  }
                                />
                                <span>Enable 2-Way Sync (Sync tasks to calendar)</span>
                              </label>

                              <div className="provider-sync-status">
                                <span>Last sync: <strong>{account.lastSynced}</strong></span>
                                <span>Cadence: <strong>{account.syncFrequency}</strong></span>
                              </div>
                            </div>

                            <div className="sub-calendars-list">
                              <span className="sub-cal-heading">Synchronized sub-calendars</span>
                              <div className="sub-cal-chips">
                                {account.calendars.map((cal) => (
                                  <label key={cal.id} className="sub-cal-checkbox">
                                    <input
                                      type="checkbox"
                                      checked={cal.enabled}
                                      onChange={(e) => {
                                        const checked = e.target.checked;
                                        setCalendars((cur) =>
                                          cur.map((c) => {
                                            if (c.id === account.id) {
                                              return {
                                                ...c,
                                                calendars: c.calendars.map((item) =>
                                                  item.id === cal.id ? { ...item, enabled: checked } : item
                                                ),
                                              };
                                            }
                                            return c;
                                          })
                                        );
                                      }}
                                    />
                                    <span>{cal.name}</span>
                                  </label>
                                ))}
                              </div>
                            </div>
                          </div>
                        )}
                      </article>
                    );
                  })}
                </div>
              </div>
            )}

            {/* NOTIFICATIONS TAB */}
            {activeTab === "notifications" && (
              <div className="settings-section-stack">
                <div className="settings-group">
                  <h3>Default Task Reminders</h3>
                  <p>When you create a task with a scheduled time, assign this default alert.</p>
                  <div className="segmented-grid">
                    {[
                      { id: "none", label: "None" },
                      { id: "at-time", label: "At time of event" },
                      { id: "15m", label: "15 minutes before" },
                      { id: "30m", label: "30 minutes before" },
                      { id: "1h", label: "1 hour before" },
                    ].map((opt) => (
                      <button
                        type="button"
                        key={opt.id}
                        className={`setting-choice-btn ${notifications.defaultReminder === opt.id ? "active" : ""}`}
                        onClick={() =>
                          setNotifications((n) => ({ ...n, defaultReminder: opt.id }))
                        }
                      >
                        {opt.label}
                      </button>
                    ))}
                  </div>
                </div>

                <div className="settings-group">
                  <h3>Digest & Review Schedules</h3>
                  <div className="toggle-card-list">
                    <div className="toggle-card">
                      <div>
                        <strong>Morning Focus Digest</strong>
                        <p>Summary of today's Q1 and Q2 outcomes sent to your dashboard.</p>
                      </div>
                      <div className="toggle-with-input">
                        <input
                          type="time"
                          value={notifications.morningDigestTime}
                          onChange={(e) =>
                            setNotifications((n) => ({ ...n, morningDigestTime: e.target.value }))
                          }
                          disabled={!notifications.morningDigest}
                        />
                        <label className="switch">
                          <input
                            type="checkbox"
                            checked={notifications.morningDigest}
                            onChange={(e) =>
                              setNotifications((n) => ({ ...n, morningDigest: e.target.checked }))
                            }
                          />
                          <span className="slider" />
                        </label>
                      </div>
                    </div>

                    <div className="toggle-card">
                      <div>
                        <strong>Daily Shutdown & Capture Prompt</strong>
                        <p>Prompt to clear your inbox and close open loops before ending work.</p>
                      </div>
                      <div className="toggle-with-input">
                        <input
                          type="time"
                          value={notifications.eveningShutdownTime}
                          onChange={(e) =>
                            setNotifications((n) => ({ ...n, eveningShutdownTime: e.target.value }))
                          }
                          disabled={!notifications.eveningShutdown}
                        />
                        <label className="switch">
                          <input
                            type="checkbox"
                            checked={notifications.eveningShutdown}
                            onChange={(e) =>
                              setNotifications((n) => ({ ...n, eveningShutdown: e.target.checked }))
                            }
                          />
                          <span className="slider" />
                        </label>
                      </div>
                    </div>

                    <div className="toggle-card">
                      <div>
                        <strong>Friday Weekly Review Alert</strong>
                        <p>Dedicated time block to reconnect your weekly accomplishments with your personal compass.</p>
                      </div>
                      <label className="switch">
                        <input
                          type="checkbox"
                          checked={notifications.weeklyReviewReminder}
                          onChange={(e) =>
                            setNotifications((n) => ({ ...n, weeklyReviewReminder: e.target.checked }))
                          }
                        />
                        <span className="slider" />
                      </label>
                    </div>

                    <div className="toggle-card">
                      <div>
                        <strong>Sound Effects</strong>
                        <p>Play subtle ambient tone upon completing tasks and milestones.</p>
                      </div>
                      <label className="switch">
                        <input
                          type="checkbox"
                          checked={notifications.soundEffects}
                          onChange={(e) =>
                            setNotifications((n) => ({ ...n, soundEffects: e.target.checked }))
                          }
                        />
                        <span className="slider" />
                      </label>
                    </div>
                  </div>
                </div>
              </div>
            )}

            {/* PRODUCTIVITY RULES TAB */}
            {activeTab === "system" && (
              <div className="settings-section-stack">
                <div className="settings-group">
                  <h3>Default Quadrant for Quick Capture</h3>
                  <p>When entering a quick thought into the Inbox bar, pre-assign this quadrant:</p>
                  <div className="segmented-grid">
                    {[
                      { id: "q2", label: "Q2 · Schedule (Important)", hint: "Covey proactive default" },
                      { id: "q1", label: "Q1 · Do Now (Urgent)", hint: "Immediate attention" },
                      { id: "q3", label: "Q3 · Delegate", hint: "Work to assign" },
                      { id: "q4", label: "Q4 · Limit", hint: "Someday / maybe" },
                    ].map((opt) => (
                      <button
                        type="button"
                        key={opt.id}
                        className={`setting-choice-btn ${productivity.defaultQuadrant === opt.id ? "active" : ""}`}
                        onClick={() =>
                          setProductivity((p) => ({ ...p, defaultQuadrant: opt.id as Quadrant }))
                        }
                      >
                        <strong>{opt.label}</strong>
                        <small>{opt.hint}</small>
                      </button>
                    ))}
                  </div>
                </div>

                <div className="settings-group">
                  <h3>{isTr ? "Davranış ve Kurallar" : "Behavior & Rules"}</h3>
                  <div className="toggle-card-list">
                    <div className="toggle-card">
                      <div>
                        <strong>{isTr ? "GTD 2 Dakika Kuralı Hatırlatıcısı" : "GTD 2-Minute Rule Prompt"}</strong>
                        <p>{isTr ? "2 dakikadan kısa süren görevler için anında yapma önerisi göster." : "Suggest immediate execution for tasks requiring less than 2 minutes of effort."}</p>
                      </div>
                      <label className="switch">
                        <input
                          type="checkbox"
                          checked={productivity.showTwoMinPrompt}
                          onChange={(e) =>
                            setProductivity((p) => ({ ...p, showTwoMinPrompt: e.target.checked }))
                          }
                        />
                        <span className="slider" />
                      </label>
                    </div>

                    <div className="toggle-card">
                      <div>
                        <strong>{isTr ? "Bugün Ekranında Kişisel Misyon Pusulası" : "Personal Mission Compass on Today View"}</strong>
                        <p>{isTr ? "Kişisel misyon ifadenizi sabah panosunun üstünde görünür tutun." : "Keep your personal mission statement visible at the top of your morning dashboard."}</p>
                      </div>
                      <label className="switch">
                        <input
                          type="checkbox"
                          checked={productivity.showMissionCompass}
                          onChange={(e) =>
                            setProductivity((p) => ({ ...p, showMissionCompass: e.target.checked }))
                          }
                        />
                        <span className="slider" />
                      </label>
                    </div>

                    <div className="toggle-card">
                      <div>
                        <strong>{isTr ? "Haftanın İlk Günü" : "First Day of the Week"}</strong>
                        <p>{isTr ? "Takvim sütun sırasını ve haftalık gözden geçirme hesaplamalarını belirler." : "Determines calendar column ordering and weekly review calculations."}</p>
                      </div>
                      <div className="segmented compact-tabs">
                        <button
                          type="button"
                          className={productivity.weekStart === "monday" ? "active" : ""}
                          onClick={() => setProductivity((p) => ({ ...p, weekStart: "monday" }))}
                        >
                          {isTr ? "Pazartesi" : "Monday"}
                        </button>
                        <button
                          type="button"
                          className={productivity.weekStart === "sunday" ? "active" : ""}
                          onClick={() => setProductivity((p) => ({ ...p, weekStart: "sunday" }))}
                        >
                          {isTr ? "Pazar" : "Sunday"}
                        </button>
                      </div>
                    </div>

                    <div className="toggle-card">
                      <div>
                        <strong>{isTr ? "Arayüz Dili" : "Interface Language"}</strong>
                        <p>{isTr ? "Çalışma alanı menüleri ve etiketleri için tercih ettiğiniz dili seçin." : "Choose your preferred display language for workspace menus and labels."}</p>
                      </div>
                      <div className="segmented compact-tabs">
                        <button
                          type="button"
                          className={productivity.language === "en" ? "active" : ""}
                          onClick={() => {
                            setProductivity((p) => ({ ...p, language: "en" }));
                            notify("Language Updated", "Interface language set to English.");
                          }}
                        >
                          English
                        </button>
                        <button
                          type="button"
                          className={productivity.language === "tr" ? "active" : ""}
                          onClick={() => {
                            setProductivity((p) => ({ ...p, language: "tr" }));
                            notify("Dil Güncellendi", "Arayüz dili Türkçe olarak ayarlandı.");
                          }}
                        >
                          Türkçe
                        </button>
                      </div>
                    </div>

                    <div className="toggle-card">
                      <div>
                        <strong>{isTr ? "Görünüm Teması" : "Appearance Theme"}</strong>
                        <p>{isTr ? "Sıcak açık tema ve yüksek kontrastlı koyu tema arasında geçiş yapın." : "Switch between warm editorial light mode and high-contrast dark mode."}</p>
                      </div>
                      <div className="segmented compact-tabs">
                        <button
                          type="button"
                          className={productivity.theme === "light" ? "active" : ""}
                          onClick={() => setProductivity((p) => ({ ...p, theme: "light" }))}
                        >
                          {isTr ? "Açık" : "Light"}
                        </button>
                        <button
                          type="button"
                          className={productivity.theme === "dark" ? "active" : ""}
                          onClick={() => setProductivity((p) => ({ ...p, theme: "dark" }))}
                        >
                          {isTr ? "Koyu" : "Dark"}
                        </button>
                      </div>
                    </div>

                    <div className="toggle-card">
                      <div>
                        <strong>{isTr ? "Varsayılan Görev Görünümü" : "Default Task View"}</strong>
                        <p>{isTr ? "Görevlerin varsayılan olarak GTD Liste veya Covey Matrisi görünümünde açılmasını seçin." : "Select whether tasks open in GTD List view or Covey Matrix view by default."}</p>
                      </div>
                      <div className="segmented compact-tabs">
                        <button
                          type="button"
                          className={productivity.defaultTaskView === "list" ? "active" : ""}
                          onClick={() => setProductivity((p) => ({ ...p, defaultTaskView: "list" }))}
                        >
                          {isTr ? "Liste Görünümü" : "List View"}
                        </button>
                        <button
                          type="button"
                          className={productivity.defaultTaskView === "matrix" ? "active" : ""}
                          onClick={() => setProductivity((p) => ({ ...p, defaultTaskView: "matrix" }))}
                        >
                          {isTr ? "Covey Matrisi" : "Covey Matrix"}
                        </button>
                      </div>
                    </div>
                  </div>
                </div>

                <div className="settings-group">
                  <h3>{isTr ? "GTD Bağlam Yönetimi" : "GTD Contexts Management"}</h3>
                  <p>{isTr ? "Sonraki Adımları ortamlara göre gruplamak için @bağlamlar oluşturun, yeniden adlandırın veya silin." : "Create, rename, or remove @contexts used to group Next Actions across environments."}</p>
                  <div style={{ display: "flex", flexWrap: "wrap", gap: "8px", marginBottom: "12px" }}>
                    {availableContexts.map((ctx) => (
                      <div
                        key={ctx}
                        style={{
                          display: "inline-flex",
                          alignItems: "center",
                          gap: "6px",
                          padding: "5px 10px",
                          borderRadius: "999px",
                          background: "rgba(92, 10, 21, 0.07)",
                          fontSize: "13px",
                        }}
                      >
                        {editingCtx === ctx ? (
                          <>
                            <input
                              value={editingCtxValue}
                              onChange={(e) => setEditingCtxValue(e.target.value)}
                              style={{ width: "85px", padding: "2px 6px", fontSize: "12px" }}
                              autoFocus
                            />
                            <button
                              type="button"
                              className="ghost-button compact"
                              style={{ padding: "2px 6px", fontSize: "11px" }}
                              onClick={() => {
                                if (editingCtxValue.trim()) {
                                  onRenameContext?.(ctx, editingCtxValue.trim());
                                }
                                setEditingCtx(null);
                              }}
                            >
                              Save
                            </button>
                          </>
                        ) : (
                          <>
                            <strong>{ctx}</strong>
                            {onRenameContext && (
                              <button
                                type="button"
                                className="icon-button"
                                style={{ width: "20px", height: "20px" }}
                                title={`Rename ${ctx}`}
                                onClick={() => {
                                  setEditingCtx(ctx);
                                  setEditingCtxValue(ctx);
                                }}
                              >
                                ✎
                              </button>
                            )}
                            {onDeleteContext && availableContexts.length > 1 && (
                              <button
                                type="button"
                                className="icon-button"
                                style={{ width: "20px", height: "20px" }}
                                title={`Delete ${ctx}`}
                                onClick={() => onDeleteContext(ctx)}
                              >
                                <Icon name="x" size={11} />
                              </button>
                            )}
                          </>
                        )}
                      </div>
                    ))}
                  </div>
                  {onAddContext && (
                    <div style={{ display: "flex", gap: "8px", maxWidth: "320px" }}>
                      <input
                        value={newCtxName}
                        onChange={(e) => setNewCtxName(e.target.value)}
                        placeholder="e.g. @library or @errands"
                      />
                      <button
                        type="button"
                        className="secondary-button compact"
                        onClick={() => {
                          if (!newCtxName.trim()) return;
                          onAddContext(newCtxName.trim());
                          setNewCtxName("");
                        }}
                      >
                        Add Context
                      </button>
                    </div>
                  )}
                </div>
              </div>
            )}

            {/* DATA & PRIVACY TAB */}
            {activeTab === "data" && (
              <div className="settings-section-stack">
                <div className="settings-callout">
                  <Icon name="shield" size={18} />
                  <div>
                    <strong>Your Data Stays Yours</strong>
                    <p>
                      Dido Trio uses local persistence and private client encryption. Export your data at any time
                      with zero vendor lock-in.
                    </p>
                  </div>
                </div>

                <div className="settings-group">
                  <h3>Data Portability & Backups</h3>
                  <div className="export-action-grid">
                    <button type="button" className="export-card" onClick={handleExportJSON}>
                      <Icon name="download" size={20} />
                      <div>
                        <strong>Full Workspace JSON Backup</strong>
                        <small>Includes tasks, sub-missions, mission statement history, and settings.</small>
                      </div>
                    </button>

                    <button type="button" className="export-card" onClick={handleExportCSV}>
                      <Icon name="download" size={20} />
                      <div>
                        <strong>Export Tasks to CSV</strong>
                        <small>Compatible with Microsoft Excel, Apple Numbers, and Google Sheets.</small>
                      </div>
                    </button>
                  </div>
                </div>

                <div className="settings-group danger-zone">
                  <h3>Account Controls</h3>
                  <div className="danger-zone-box">
                    <div>
                      <strong>Sign Out of Session</strong>
                      <p>Sign out of Alex Morgan on this device. Local workspace remains cached.</p>
                    </div>
                    <button type="button" className="secondary-button compact danger" onClick={onSignOut}>
                      Sign out
                    </button>
                  </div>
                </div>
              </div>
            )}
          </div>

          <footer className="settings-footer">
            <span className="settings-version">Dido Trio v2.4 · Built with purpose</span>
            <button type="button" className="primary-button" onClick={onClose}>
              Done
            </button>
          </footer>
        </section>
      </div>
    </div>
  );
}
