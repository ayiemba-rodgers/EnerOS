# Changelog

This file lists the changes of each release. Each release also names the OpenEMS release it is built on and its known defects.

## Unreleased

Built on OpenEMS 2026.12.0. Not ready for use at a site.

### Added

- Backend: directory of sites, roles, and Edge keys; Edge gate; permission check; login with Keycloak; audit store; configuration delivery.
- Edge: local access; configuration store; Channel quality; hardware limits; order of the Controllers; site grid settings; self-consumption; grid limit; Time-of-Use schedule; backup coordination; clock check; log.
- UI: login on Keycloak's own page.
- Build scripts for the three programs and the UI.
- Test scripts for the complete chain and for long runs.
- Simulation of a site, to try EnerOS without hardware.
- Guides for getting started, simulation, the modules, the settings, the login, and module development, in `docs`.

### Not built yet

- Safe state, remote setpoints, telemetry buffer, alarms, and the EnerOS views in the UI.
