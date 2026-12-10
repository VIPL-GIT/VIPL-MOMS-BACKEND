# telemedicine-service

**Purpose:** Teleconsultation (video / audio OPD) for MOMS, and the organisation's hub-and-spoke telemedicine
network for State-run public health systems: State hub / Medical College -> District Hospital -> Sub-District
Hospital -> CHC -> PHC -> Ayushman Arogya Mandir (AAM, sub-health-centre level).

- Port: `8102`
- Database: `telemedicine_service` (`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`)
- Base API: `/api/v1/telemedicine/**` (routed by the API Gateway)
- Subscription feature: `OPD_APPOINTMENTS` (a teleconsultation is an OPD visit held over video)

## Phase 1 scope (this service)

| Area | What it does |
|---|---|
| Sessions | One session per `TELECONSULTATION` appointment, created on first use (staff or patient). Unguessable room name. |
| Consent | Telemedicine Practice Guidelines 2020: patient joining from the app = patient-initiated consent; otherwise staff record VERBAL / WRITTEN / ELECTRONIC consent. A session never goes LIVE without consent. |
| Joining | Assigned doctor (moderator), a health worker with the patient (ASSISTANT, after consent), or the patient from the MOMS Patient app (from 15 min before the slot). Each join returns a personal, short-lived room token. |
| Audio fallback | `VIDEO` / `AUDIO` mode per session for weak connections; switchable during the consultation. |
| Activity log | Opened, consent, joined, mode change, ended, cancelled: per session, plus audit events to audit-service. |
| Network | Place each hospital at its level, with the hub it escalates to and its ABDM Health Facility Registry (HFR) ID. Rules: hubs sit above spokes, no loops. |
| Dashboard | Teleconsultations per facility over a period (total, completed, cancelled, open, average minutes). |

The clinical record (encounter, diagnosis, e-prescription, orders) stays in treatment-service. ABHA / ABDM stays in
integration-service. This service does not change appointment-service, hospital-service or notification-service.

## Video engine: Jitsi Meet (self-hosted)

The service drives a self-hosted [Jitsi Meet](https://jitsi.github.io/handbook/) server through the `VideoProvider`
interface, so another engine can be added later without touching the rest of the service.

Run Jitsi in the State Data Centre with JWT ("token") authentication, e.g. with
[docker-jitsi-meet](https://github.com/jitsi/docker-jitsi-meet):

```
ENABLE_AUTH=1
AUTH_TYPE=jwt
JWT_APP_ID=moms
JWT_APP_SECRET=<same value as MOMS_TELE_JITSI_APP_SECRET>
```

| Variable | Default | Meaning |
|---|---|---|
| `MOMS_TELE_JITSI_URL` | `https://localhost:8443` | Jitsi server base URL |
| `MOMS_TELE_JITSI_APP_ID` | `moms` | JWT issuer, must equal `JWT_APP_ID` |
| `MOMS_TELE_JITSI_APP_SECRET` | *(empty)* | HS256 secret, at least 32 bytes. **Required** unless `MOMS_ENVIRONMENT` is local/dev/test: start-up is refused without it. |
| `MOMS_TELE_JOIN_TOKEN_MINUTES` | `120` | Validity of a room token |
| `MOMS_TELE_PATIENT_EARLY_JOIN_MINUTES` | `15` | How early a patient may enter |

## API

Permissions reuse the existing OPD and hospital catalogue; no auth-service change is needed.

| Method & path | Permission | Purpose |
|---|---|---|
| `POST /api/v1/telemedicine/sessions` `{appointmentId, mode?}` | appointment.book / checkin / consult | Open (or return) the session of an appointment |
| `GET /api/v1/telemedicine/sessions?date=&doctorId=&status=` | appointment.read | Day list at the current hospital |
| `GET /api/v1/telemedicine/sessions/{id}` · `/by-appointment/{appointmentId}` · `/{id}/events` | appointment.read | Read |
| `POST /api/v1/telemedicine/sessions/{id}/consent` `{mode}` | appointment.checkin / consult | Record consent |
| `POST /api/v1/telemedicine/sessions/{id}/join` `{role?: DOCTOR\|ASSISTANT, audioOnly?}` | appointment.consult / checkin | Room ticket (no-store) |
| `PATCH /api/v1/telemedicine/sessions/{id}/mode` `{mode}` | appointment.consult / checkin | Video / audio |
| `POST /api/v1/telemedicine/sessions/{id}/end` `{note?}` | appointment.consult | End (assigned doctor or appointment.manage) |
| `POST /api/v1/telemedicine/sessions/{id}/cancel` `{reason}` | appointment.cancel / consult | Cancel before it is live |
| `GET /api/v1/telemedicine/me/sessions` | patient.self.read | Patient app: my teleconsultations |
| `GET /api/v1/telemedicine/me/appointments/{appointmentId}?hospitalId=` | patient.self.read | Patient app: session of my appointment |
| `POST /api/v1/telemedicine/me/appointments/{appointmentId}/join?hospitalId=` | patient.self.read | Patient app: join |
| `GET /api/v1/telemedicine/network` | hospital.read / appointment.read | Network |
| `PUT /api/v1/telemedicine/network/facilities/{hospitalId}` | tenant.configuration.manage / hospital.update | Place / update a facility |
| `DELETE /api/v1/telemedicine/network/facilities/{hospitalId}` | tenant.configuration.manage / hospital.update | Remove (not while it has spokes) |
| `GET /api/v1/telemedicine/dashboard?from=&to=` | hospital.read / tenant.read | Per-facility figures |

## Tests

```
mvn -pl telemedicine-service test                                  # unit tests
MOMS_IT_DB_URL=jdbc:postgresql://localhost:5432/telemedicine_it \
  mvn -pl telemedicine-service test -Dtest='*Test,*IT'             # + schema boot and end-to-end flow on PostgreSQL
```

## Next phases (not in this service yet)

1. **Spoke-to-hub referral:** a PHC / CHC medical officer requests a specialist at the hub; specialist roster,
   on-call queue, response-time targets and escalation; cross-facility access to the case.
2. **Store-and-forward and devices:** images, tele-ECG, reports reviewed later by the hub.
3. **Ayushman Bharat:** PM-JAY eligibility and referral to empanelled hospitals; AAM service-package tagging;
   ABDM care-context linking of teleconsultation records; HMIS / NCD reporting.
4. **Messages:** a dedicated teleconsultation SMS / WhatsApp template with the join link (needs a template in
   notification-service). The patient app page to link to is `/patient/teleconsult/{appointmentId}?hospitalId={hospitalId}`.
