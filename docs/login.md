# Login

> [!WARNING]
> EnerOS is in development and is **not ready for use at a site**.

Users log in on the page of [Keycloak](https://www.keycloak.org), so Backend and the UI never handle a password. Tested with Keycloak 26.8.4.

## Set Up Keycloak

1. Copy [`keycloak/eneros-realm.json`](../keycloak/eneros-realm.json) into the `data/import` folder of Keycloak.
2. Set `ENEROS_UI_URL` to the address of the UI, for example `https://eneros.example.com`, and start Keycloak once with `--import-realm`. The file holds no secret.
3. In the Keycloak admin console, copy the secret of the client `eneros` to the Backend settings below, and that of `eneros-audit` to the settings of the [audit store](settings/backend.md#audit-store). Create the users. Users have no way to reset a password themselves until an e-mail server is set up.

| Settings file on Backend | Setting |
|---|---|
| `EnerOS.Login` | Must exist. Without it, no user can log in. `keycloakUrl` is the `https://` address of Keycloak, without the realm. `uiUrl` is the `https://` address of the UI. `clientSecret` is the secret of the Keycloak client `eneros`. `realm` and `clientId` are `eneros` by default. |
| `Ui.Websocket` | See the settings of the [permission check](settings/backend.md#permission-check). |

`Authentication.OAuth` and `Authentication.OAuth.ClientConfig` of OpenEMS are not used. Remove their settings files.

## Sessions and Users

A session ends at logout, and at the latest after 12 hours. Backend asks Keycloak every 5 minutes whether a login is still valid, and closes the connection if it is not. These times are in the Keycloak realm. To end the sessions of a user, disable the user or end the sessions in the Keycloak admin console.

The ID of a user, which the directory and `first-administrator.sh` need, is on the page of the user in the Keycloak admin console.

## First Platform Administrator

A new directory gives nobody access. On the Backend host, as the user that runs Backend:

```bash
openems/first-administrator.sh <directory folder> <User-ID> <Site-ID> <Edge-ID> <site name>
```

Then restart Backend. The User-ID is the ID of the user in Keycloak. The command also registers the first site. It works only while there is no Platform Administrator, and the Backend log shows the result. This user can then add sites, roles, and Edge keys with the [requests of the directory](settings/backend.md#requests-of-the-directory).

---

This guide is licensed under [CC BY 4.0](../LICENSE-CC-BY-4.0).
