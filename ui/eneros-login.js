// SPDX-License-Identifier: AGPL-3.0-or-later
// EnerOS login. Loaded before the OpenEMS UI.
//
// Replaces the login form of the OpenEMS UI with a button that opens Keycloak's
// own login page, and never sends a password to Backend. No OpenEMS file is
// changed. See the Security and Access Control Plan, section 7.1.
(() => {
  "use strict";
  const COOKIE = "oauthredirectstate"; // The OpenEMS UI finishes the login with it
  const CALLBACK = "oauthcallback";
  const OEM = "openems"; // The name that the OpenEMS UI sends with each login request
  const TIMEOUT = 10000;
  const LOGIN_ENDED = 4001; // Backend closes the connection with this code
  const NativeWebSocket = window.WebSocket;

  // --- The connection of the UI: remember its address, and notice the end of the login ---
  let backend = null;
  window.WebSocket = new Proxy(NativeWebSocket, {
    construct(target, args, newTarget) {
      backend = String(args[0]);
      const socket = Reflect.construct(target, args, newTarget === window.WebSocket ? target : newTarget);
      // The OpenEMS UI would stay on its page and show old or no values
      socket.addEventListener("close", (event) => {
        if (event.code === LOGIN_ENDED) location.replace(document.baseURI);
      });
      return socket;
    },
  });

  // --- No password goes to Backend, whatever the page does ---------------------
  const nativeSend = NativeWebSocket.prototype.send;
  NativeWebSocket.prototype.send = function send(data) {
    if (typeof data === "string" && data.includes("authenticateWithPassword")) {
      console.error("EnerOS: a password is never sent to Backend");
      return;
    }
    return nativeSend.call(this, data);
  };

  // --- A login that was not finished must not disturb the next one ------------
  if (!location.pathname.endsWith("/" + CALLBACK)) {
    document.cookie = `${COOKIE}=; path=/; max-age=0`;
  }

  /** Asks Backend for the address of Keycloak's login page. */
  function initiateConnect() {
    return new Promise((resolve, reject) => {
      if (backend === null) {
        reject(new Error("no address"));
        return;
      }
      const id = crypto.randomUUID();
      const socket = new NativeWebSocket(backend);
      const timer = setTimeout(() => finish(reject, new Error("timeout")), TIMEOUT);
      function finish(done, value) {
        clearTimeout(timer);
        socket.close();
        done(value);
      }
      socket.onerror = () => finish(reject, new Error("no connection"));
      socket.onclose = () => finish(reject, new Error("closed"));
      socket.onmessage = (event) => {
        const message = JSON.parse(event.data);
        if (message.id !== id) return;
        if (message.result?.loginUrl) finish(resolve, message.result);
        else finish(reject, new Error("refused"));
      };
      socket.onopen = () => socket.send(JSON.stringify({
        jsonrpc: "2.0", id, method: "authenticateWithOAuth",
        params: { payload: { jsonrpc: "2.0", id: crypto.randomUUID(), method: "initiateConnect",
          params: { oem: OEM, redirectUri: new URL(CALLBACK, document.baseURI).href } } },
      }));
    });
  }

  async function login(button, message) {
    button.disabled = true;
    message.textContent = "";
    try {
      const result = await initiateConnect();
      const url = new URL(result.loginUrl);
      // Always ask for the password, so that a login does not outlive a logout on a shared computer
      url.searchParams.set("prompt", "login");
      const state = encodeURIComponent(JSON.stringify({ ...result, href: CALLBACK }));
      const secure = location.protocol === "https:" ? "; secure" : "";
      document.cookie = `${COOKIE}=${state}; path=/; max-age=3600; samesite=lax${secure}`;
      location.assign(url);
    } catch (e) {
      console.error("EnerOS login:", e.message);
      message.textContent = "The login service cannot be reached. Try again in a moment.";
      button.disabled = false;
    }
  }

  // --- The login page. Style rules alone show it where the UI shows its form ---
  const style = document.createElement("style");
  style.textContent = `
    login ion-card { display: none !important; }
    #eneros-login { display: none; }
    body:has(login:not(.ion-page-hidden)) #eneros-login {
      display: flex; flex-direction: column; align-items: center; gap: 16px;
      position: fixed; left: 50%; top: 40%; transform: translate(-50%, -50%); z-index: 1000;
      box-sizing: border-box; width: min(360px, 90vw); padding: 32px 24px; border-radius: 12px;
      background: #fff; color: #1f2933; box-shadow: 0 2px 12px #0003;
      font: 16px/1.4 system-ui, sans-serif; text-align: center;
    }
    #eneros-login h1 { margin: 0; font-size: 22px; }
    #eneros-login p { margin: 0; }
    #eneros-login p:empty { display: none; }
    #eneros-login [role=alert] { color: #9a3412; }
    #eneros-login button {
      width: 100%; min-height: 48px; border: 0; border-radius: 8px; cursor: pointer;
      background: #1f2933; color: #fff; font: inherit; font-weight: 600;
    }
    #eneros-login button:focus-visible { outline: 3px solid #2f80ed; outline-offset: 2px; }
    #eneros-login button:disabled { opacity: .6; cursor: default; }`;
  document.head.append(style);

  addEventListener("DOMContentLoaded", () => {
    const box = document.createElement("main");
    const title = document.createElement("h1");
    const button = document.createElement("button");
    const message = document.createElement("p");
    box.id = "eneros-login";
    title.textContent = "EnerOS";
    button.type = "button";
    button.textContent = "Sign in";
    message.setAttribute("role", "alert");
    button.onclick = () => login(button, message);
    // Back from Keycloak with the back button: the page can still be in its old state
    addEventListener("pageshow", () => { button.disabled = false; });
    box.append(title, button, message);
    document.body.append(box);
  });
})();
