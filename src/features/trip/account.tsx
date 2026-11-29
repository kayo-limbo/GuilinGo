"use client";

import { useEffect, useState, type FormEvent } from "react";
import { ApiError, loginAccount, logoutAccount, registerAccount, type Account } from "./api";

const usernamePattern = /^[\p{L}\p{N}_]{2,20}$/u;

export function AccountPanel({ user, onChange, onSuccess }: { user: Account | null; onChange: (user: Account | null) => void; onSuccess: () => void }) {
  const [mode, setMode] = useState<"login" | "register">("login");
  const [username, setUsername] = useState("");
  const [password, setPassword] = useState("");
  const [confirm, setConfirm] = useState("");
  const [message, setMessage] = useState("");
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (!user) setMode("login");
  }, [user]);

  async function submit(event: FormEvent) {
    event.preventDefault();
    const name = username.trim();
    if (!usernamePattern.test(name)) {
      setMessage("用户名需要是 2 到 20 位字母、数字或下划线。");
      return;
    }
    if (password.length < 8 || password.length > 64) {
      setMessage("密码需要是 8 到 64 位。");
      return;
    }
    if (mode === "register" && confirm !== password) {
      setMessage("两次输入的密码不一致。");
      return;
    }
    setBusy(true);
    setMessage("");
    try {
      if (mode === "register") {
        await registerAccount(name, password);
        await logoutAccount();
        setUsername(name);
        setConfirm("");
        setMode("login");
        setMessage("注册成功，请登录。");
        return;
      }
      onChange(await loginAccount(name, password));
      setPassword("");
      setConfirm("");
      onSuccess();
    } catch (error) {
      setMessage(error instanceof ApiError ? error.message : mode === "register" ? "注册没有完成，请稍后重试。" : "登录没有完成，请稍后重试。");
    } finally {
      setBusy(false);
    }
  }

  async function logout() {
    setBusy(true);
    try { await logoutAccount(); onChange(null); }
    finally { setBusy(false); }
  }

  if (user) return <main className="account">
    <section className="account-card">
      <h1>已登录</h1>
      <p className="account-name">{user.username}</p>
      <p className="account-note">这个账号保存在这台浏览器里。不登录也可以安排行程。</p>
      <button className="secondary" type="button" disabled={busy} onClick={() => void logout()}>退出登录</button>
    </section>
  </main>;

  return <main className="account">
    <form className="account-card" onSubmit={submit}>
      <h1>账号</h1>
      <div className="account-switch" role="tablist">
        <button type="button" aria-pressed={mode === "login"} onClick={() => { setMode("login"); setMessage(""); }}>登录</button>
        <button type="button" aria-pressed={mode === "register"} onClick={() => { setMode("register"); setMessage(""); }}>注册</button>
      </div>
      <div className="account-fields">
        <label>用户名<input name="username" autoComplete="username" value={username} onChange={event => setUsername(event.target.value)} /></label>
        <label>密码<input name="password" type="password" autoComplete={mode === "register" ? "new-password" : "current-password"} value={password} onChange={event => setPassword(event.target.value)} /></label>
        {mode === "register" && <label>再次输入密码<input name="confirm" type="password" autoComplete="new-password" value={confirm} onChange={event => setConfirm(event.target.value)} /></label>}
      </div>
      {message && <p className={mode === "login" && message === "注册成功，请登录。" ? "account-success" : "account-error"} role={message === "注册成功，请登录。" ? "status" : "alert"}>{message}</p>}
      <button className="primary" type="submit" disabled={busy}>{busy ? "正在提交" : mode === "register" ? "注册" : "登录"}</button>
      <p className="account-note">不登录也可以安排行程。用户名 2 到 20 位，密码至少 8 位。</p>
    </form>
  </main>;
}
