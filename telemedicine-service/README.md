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

## Phase 2: spoke-to-hub referrals

A PHC / CHC / AAM medical officer (the **spoke**) asks a specialist at a higher facility (the **hub**) for help with a
patient, either live on video or as a written question answered later.

1. The hub keeps a **telemedicine roster**: which doctor covers which specialty, on which day, between which times.
2. The spoke picks a hub from `/referrals/hubs`: the hubs above it in the network, nearest first, with who is on duty
   now. It records the patient's consent and a short clinical summary (complaint, history, vitals, question).
3. The hub's on-duty doctors get a worklist notification. One **accepts** (a coordinator with `appointment.manage`
   can assign another roster doctor). For a **LIVE** referral this opens a video room: the specialist joins as
   moderator, the spoke health worker with the patient joins as assistant.
4. The specialist writes **advice** (assessment, medicines, investigations, follow-up, transfer recommended or not).
   A written (ASYNC) referral can be answered without accepting first. The spoke then **closes** it.
5. The hub can **decline** it, or **escalate** it to the next hub up (e.g. District Hospital → Medical College).
6. **Response targets:** EMERGENCY 30 min, URGENT 4 h, ROUTINE 24 h. A background job (every minute, one instance at
   a time) moves a referral nobody accepted in time to the next hub, up to `max-escalations` times. At the top it
   flags it once to every doctor with `appointment.consult` at that hub.

A referral is visible only to the referring facility and the hub currently holding it; the side (SPOKE / HUB) comes
from the caller's working hospital.

| Method | Path (`/api/v1/telemedicine`) | Permission |
|---|---|---|
| GET | `/referrals/specialties`, `/referrals/hubs?specialty=` | appointment.read or treatment.read |
| POST | `/referrals` | treatment.encounter.manage or appointment.consult |
| GET | `/referrals?box=INCOMING\|OUTGOING&status=&overdue=`, `/referrals/{id}`, `/referrals/{id}/events` | appointment.read or treatment.read |
| POST | `/referrals/{id}/accept`, `/decline`, `/escalate`, `/advice` | appointment.consult (hub) |
| POST | `/referrals/{id}/join` | consult (hub doctor) or encounter.manage / check-in (spoke) |
| POST | `/referrals/{id}/close`, `/cancel` | treatment.encounter.manage or appointment.consult (spoke) |
| GET / POST / PUT / DELETE | `/roster`, `/roster/{id}` | read: appointment.read; change: appointment.schedule.manage |

The organisation dashboard (`/dashboard`) now also returns `referrals`: per hub, received, advised, declined, open,
overdue and the average minutes to accept.

| Setting | Environment variable | Default |
|---|---|---|
| `moms.telemedicine.referral.emergency-target` | `MOMS_TELE_REFERRAL_EMERGENCY_TARGET` | `PT30M` |
| `moms.telemedicine.referral.urgent-target` | `MOMS_TELE_REFERRAL_URGENT_TARGET` | `PT4H` |
| `moms.telemedicine.referral.routine-target` | `MOMS_TELE_REFERRAL_ROUTINE_TARGET` | `PT24H` |
| `moms.telemedicine.referral.auto-escalate` | `MOMS_TELE_REFERRAL_AUTO_ESCALATE` | `true` |
| `moms.telemedicine.referral.max-escalations` | `MOMS_TELE_REFERRAL_MAX_ESCALATIONS` | `2` |
| `moms.telemedicine.referral.job-interval` | `MOMS_TELE_REFERRAL_JOB_INTERVAL` | `PT1M` |

## Phase 3: Ayushman Bharat

- **ABDM (ABHA):**
  - A timeline endpoint (`/api/v1/telemedicine/internal/history/events`, service token only) reports completed
    teleconsultations and referrals with advice.
  - integration-service reads it, so **specialist advice becomes an OP-consultation care context** at the referring
    facility, which the patient can link to their ABHA.
  - healthcare-consumer-service reads it for the patient's clinical history.
- **Ayushman Arogya Mandir (AAM):**
  - Facilities can be marked AAM-designated.
  - Teleconsultations (`PATCH /sessions/{id}/service-package`) and referrals can be tagged with one of the 13 CPHC
    service packages.
  - The dashboard adds referrals sent per facility and counts per service package.
- **PM-JAY:**
  - Network hospitals can be marked empanelled.
  - A referral records the patient's PM-JAY status and ID as checked by staff (`POST /referrals/{id}/pmjay`; also
    `billing.payer.manage`). An ABHA number is never treated as proof of cover.
  - `GET /referrals/{id}/transfer-options` lists the hospitals above the referring facility with their empanelment,
    so a recommended transfer can go where treatment is cashless.
  - Online beneficiary checks need the state's NHA onboarding and are not included.

See [TESTING.md](TESTING.md) for automated tests and the manual test scripts.

## Phase 4: store-and-forward

Files are sent with a referral for the hub to review later: ECG tracings, X-ray and clinical photographs, fundus
photographs, laboratory and imaging reports. "Written advice" referrals are now labelled **store-and-forward**.

- **Upload:** the file goes to the central file store (records-service), category `TELE_ATTACHMENT`, with its
  normal type and size checks. Then `POST /referrals/{id}/attachments` links it with its kind, a note and when it was
  taken. Either side may add files while the referral is open; at most 20 per referral.
- **Open:** `GET /referrals/{id}/attachments/{attachmentId}/content`. telemedicine-service allows only the referring
  facility and the hub currently holding the referral, then reads the bytes over the file store's internal API.
  The file store itself refuses direct access to these files. Every opening is audited. Files follow the referral
  when it is escalated.
- **Review:** `POST /referrals/{id}/attachments/{attachmentId}/review` records the specialist's finding per file.
  Reviewing a store-and-forward referral assigns it to that specialist, like advising does. The referral shows how
  many files are not reviewed yet.
- **Questions:** `POST /referrals/{id}/request-info` (hub) and `POST /referrals/{id}/info-reply` (spoke): the
  specialist asks for more (another view, a lab value) and the referring facility answers.
- **Remove:** `DELETE /referrals/{id}/attachments/{attachmentId}`, only by the side that sent the file, before it is
  reviewed and while the referral is open.

## Next phases (not in this service yet)

1. **Devices:** direct feeds from ECG machines and other devices; DICOM viewing through PACS.
2. **Ayushman Bharat, further:** online PM-JAY beneficiary check and pre-authorisation (NHA TMS) once the state is
   onboarded; HMIS / NCD portal reporting.
3. **Messages:** a dedicated teleconsultation SMS / WhatsApp template with the join link (needs a template in
   notification-service). The patient app page to link to is `/patient/teleconsult/{appointmentId}?hospitalId={hospitalId}`.
