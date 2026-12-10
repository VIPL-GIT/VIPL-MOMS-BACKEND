# Testing telemedicine: guide for the MOMS team

This guide has three parts:

1. **Automated tests:** a developer runs them in about 5 minutes; nothing else needs to be running.
2. **Test environment:** what QA needs before testing by hand.
3. **Manual test scripts:** step by step, with expected results, for:
   - teleconsultation (Phase 1)
   - spoke-to-hub referral (Phase 2)
   - Ayushman Bharat (Phase 3)
   - store-and-forward (Phase 4)

Work on the `feature/telemedicine` branch of both repositories. Use test patients only; never real patient data on a
test server.

---

## 1. Automated tests (developers)

You need Java 17, Maven and a local PostgreSQL. The tests create their own tables (Flyway) in an empty database.

```bash
createdb telemedicine_it          # once; drop and re-create it for a clean run
cd vipl-moms-backend
MOMS_IT_DB_URL=jdbc:postgresql://localhost:5432/telemedicine_it \
  mvn -B -pl telemedicine-service test -Dtest='*Test,*IT' -Dsurefire.failIfNoSpecifiedTests=false
```

The datasource user and password come from `src/test/resources/config/application.properties`, as in the other
services. Without `MOMS_IT_DB_URL`, the `*IT` tests are skipped and only the unit tests run.

| Test | What it proves |
|---|---|
| `JitsiVideoProviderTest`, `SessionLifecycleTest`, `NetworkRulesTest`, `ReferralRulesTest` | Room tokens, session states, network rules, roster hours, response targets |
| `SchemaBootIT` | All migrations apply on PostgreSQL and the service starts |
| `TeleconsultationFlowIT` | Phase 1 end to end: network, open, consent, doctor and patient join, end, timeline, dashboard |
| `SpokeToHubReferralFlowIT` | Phase 2 end to end: roster, hubs, refer, accept, both join, advise, close, decline, escalation by hand and by the overdue job |
| `AyushmanBharatIT` | Phase 3: PM-JAY and AAM flags, service packages, PM-JAY status, transfer options, ABDM/patient timeline, AAM dashboard |
| `StoreAndForwardIT` | Phase 4: attach, open (only spoke and current hub), review, ask and answer, remove rules, files follow escalation |

Phase 4 also touched records-service (the central file store). Its file tests use their own password variable:

```bash
createdb records_it
MOMS_IT_DB_URL=jdbc:postgresql://localhost:5432/records_it MOMS_IT_DB_PASSWORD=<your local password> \
  mvn -B -pl records-service test -Dtest='File*,TeleAttachment*' -Dsurefire.failIfNoSpecifiedTests=false
```

`TeleAttachmentFilesIT` proves telemedicine files cannot be opened directly from the file store, only through
telemedicine-service for the right referral.

Frontend:

```bash
cd vipl-moms-frontend
node --test tests/*.test.mjs      # includes tests/telemedicine.test.mjs
npx vite build
```

---

## 2. Test environment (QA)

### 2.1 Services to run

Run these services:

- Core: eureka-server, api-gateway, auth-service, tenant-service, hospital-service, administration-service.
- Clinical: healthcare-consumer-service, appointment-service, treatment-service, notification-service.
- For Phase 4 files: records-service (the central file store).
- For the Phase 3 ABDM check: integration-service.
- telemedicine-service on port 8102, plus the frontend.

The IntelliJ compound run configuration "_MOMS all services" already includes telemedicine-service.

### 2.2 Video server (Jitsi)

Pick one option:

| Option | When | How |
|---|---|---|
| **A. Quick trial** | First look, dev laptop | Leave `MOMS_TELE_JITSI_APP_SECRET` empty, keep `MOMS_ENVIRONMENT=dev` and set `MOMS_TELE_JITSI_BASE_URL=https://meet.jit.si`. Rooms open on the public Jitsi server **without** our access control, and meet.jit.si may ask the first person in a room to sign in. **Test data only.** |
| **B. Proper test server** (recommended for QA) | Before sign-off | Install [docker-jitsi-meet](https://jitsi.github.io/handbook/docs/devops-guide/devops-guide-docker) on a test VM with a DNS name and HTTPS. In its `.env`, set `ENABLE_AUTH=1`, `AUTH_TYPE=jwt`, `JWT_APP_ID=moms` and `JWT_APP_SECRET=<a long random value>`. Then set the same secret in `MOMS_TELE_JITSI_APP_SECRET` and the server address in `MOMS_TELE_JITSI_BASE_URL`. |

With option B, a join link only works for the person it was issued to, for one room, for 2 hours. That is what
production will do.

Camera and microphone need HTTPS, or `localhost`. To test two people, use two devices, or two different browsers on
one machine, for example Chrome and Firefox.

### 2.3 Test data

Under one organisation (tenant), create these hospitals:

| Hospital | Telemedicine level | Notes |
|---|---|---|
| Govt Medical College (MC) | MEDICAL_COLLEGE, hub | PM-JAY empanelled |
| District Hospital (DH) | DISTRICT_HOSPITAL, hub | escalates to MC |
| PHC Keragodu (PHC) | PHC | escalates to DH; tick "Ayushman Arogya Mandir" |
| AAM Hosahalli (AAM) | AAM_SHC | escalates to PHC or DH |

### 2.4 Test users

Give each user a staff record, so that "Dr. X" names appear. Set each user's working hospital as shown below, and
give them these permissions (existing MOMS permissions; no new ones are needed):

| User | Works at | Permissions |
|---|---|---|
| State admin | (organisation) | `tenant.configuration.manage`, `hospital.read`, `tenant.read` |
| Front desk | MC | `appointment.read`, `appointment.book`, `appointment.checkin`, `appointment.cancel` |
| Doctor (teleconsult) | MC | `appointment.read`, `appointment.consult`, `treatment.encounter.create` |
| Medical officer | PHC | `appointment.read`, `treatment.read`, `treatment.encounter.manage` |
| CHO | AAM | `appointment.read`, `treatment.read`, `treatment.encounter.manage` |
| Specialist 1 | DH | `appointment.read`, `appointment.consult` |
| Specialist 2 | DH | `appointment.read`, `appointment.consult` |
| Coordinator | DH | `appointment.read`, `appointment.consult`, `appointment.manage`, `appointment.schedule.manage` |
| Specialist 3 | MC | `appointment.read`, `appointment.consult` |
| Arogya Mitra / billing | DH | `appointment.read`, `billing.payer.manage` |

Also create:

- **Patients:** two test patients. One must have a MOMS Patient app login, for the patient-app check.
- **Doctor schedule:** a schedule for the teleconsult doctor, so that appointments can be booked.

---

## 3. Manual test scripts

Mark each step Pass or Fail. For a Fail, note the screen, the time, the user, and the message or screenshot.

### Phase 1: teleconsultation (appointment based)

| # | Who | Steps | Expected |
|---|---|---|---|
| 1.1 | State admin | Telemedicine › Network: add MC, DH, PHC and AAM as in 2.3 | Saved. MC and DH show "Hub". Trying to make MC escalate to the PHC is refused ("not a hub" / must be higher). |
| 1.2 | Front desk (MC) | Appointments › Book: patient, teleconsult doctor, visit type **Teleconsultation**, a slot 5–10 min ahead | Booked. Telemedicine › Teleconsultations lists it. |
| 1.3 | Front desk | Book a normal OPD (visit type New) | It is not listed as a teleconsultation, and has no "Video consult" link. |
| 1.4 | Front desk | Open the teleconsultation | The consult room opens with status Scheduled. Opening it again shows the same session (no duplicate). |
| 1.5 | Front desk | Record consent: Verbal | Consent shows Verbal with the time. The activity list shows "Consent recorded". |
| 1.6 | Another doctor (not the assigned one) | Open the room and click Join as doctor | Refused: only the treating doctor can conduct it. |
| 1.7 | Assigned doctor | Join as doctor | A new window opens the video room with the doctor's name. The status becomes Waiting or Live. |
| 1.8 | Front desk | Join with the patient (health worker) | Joins the same room. The doctor sees them. The status is Live. |
| 1.9 | Patient (app) | Patient app › Appointments › Video consultation, within 15 min of the slot | Joins the same room. Consent is recorded automatically if it was not recorded yet. Trying earlier than 15 min before gives a "too early" message. |
| 1.10 | Doctor | Click Audio only, then re-join | The room reopens without video. |
| 1.11 | Doctor | Start notes & prescription, write a note, return | The encounter opens with type Teleconsultation. "Open notes & prescription" appears in the room. |
| 1.12 | Doctor | End teleconsultation with a closing note | Status Ended, with the duration in minutes. Joining again is refused. |
| 1.13 | Front desk | Cancel a different, not-started teleconsultation with a reason | Status Cancelled. A reason under 3 characters is refused. |
| 1.14 | State admin | Telemedicine › Dashboard, today | Shows total, completed and cancelled counts per facility, and average minutes. |
| 1.15 | Anyone | Copy a join link and open it as another user (option B Jitsi only) | The link works only for the user it was issued to, and expires after 2 hours. |

### Phase 2: spoke-to-hub referral

| # | Who | Steps | Expected |
|---|---|---|---|
| 2.1 | Coordinator (DH) | Telemedicine › Specialist roster: add Specialist 1, General Medicine, every day, from now until 2 hours from now. Add Specialist 2, Paediatrics, on another day. | Both listed. Specialist 1 shows "On duty now"; Specialist 2 shows "Off duty". Users without schedule management cannot add duties. |
| 2.2 | Medical officer (PHC) | Specialist referrals › Refer to a specialist: patient, General Medicine, Emergency, Live video, consent Verbal, chief complaint and vitals | The hub list shows DH first ("Nearest hub") with Specialist 1 on duty, then MC. The referral is sent with status Requested and "30 min left". |
| 2.3 | Specialist 1 (DH) | Specialist referrals › Incoming | The referral is at the top, with an Emergency badge and time left. A notification arrives (worklist item). |
| 2.4 | Specialist 3 (MC) | Try to open the referral link | Not found: the MC cannot see a referral held by the DH. |
| 2.5 | Medical officer | Open the referral and look for Join | No Join button yet ("room opens when the specialist accepts"). |
| 2.6 | Specialist 1 | Accept | Status Accepted, specialist Dr. …; the PHC is notified. Specialist 2 trying to accept is refused ("already accepted"). |
| 2.7 | Specialist 1, then MO | Both click Join | Both are in one room: the specialist as moderator, the MO with the patient. |
| 2.8 | Specialist 2 | Try Join | Refused: only the accepting specialist. |
| 2.9 | Specialist 1 | Write Advice (assessment, advice, medicines, tick "Recommend transfer") and send | Status Advised; the video room is closed. The PHC sees the advice card. |
| 2.10 | Medical officer | Close referral with an outcome note | Status Closed. The timeline shows Requested → Consent → Accepted → Joined → Advised → Closed. |
| 2.11 | MO | New **routine, written-advice** referral | Specialist 1 can send advice straight away without accepting; the referral is assigned to Specialist 1. |
| 2.12 | MO, then Specialist 1 | New referral; Specialist 1 declines it with a reason | Status Declined, with the reason shown at the PHC. |
| 2.13 | MO, then Specialist 1 | New referral; Specialist 1 clicks Escalate with a reason | The referral moves to the MC ("Escalated ×1"). It disappears from the DH list and appears at the MC. Escalating again at the MC is refused ("no higher hub"). |
| 2.14 | MO | Cancel an open referral with a reason | Status Cancelled; any room is closed. |
| 2.15 | Tester + MO | Set `MOMS_TELE_REFERRAL_EMERGENCY_TARGET=PT2M` and restart telemedicine-service, then send an Emergency referral to the DH and wait 3 minutes | It shows "Overdue" in the DH incoming list, then moves to the MC automatically. The timeline says "No specialist accepted within the response target". At the top hub, after the target passes again, it is flagged once (OVERDUE), not escalated. |
| 2.16 | State admin | Dashboard | The "Specialist referrals by hub" table shows received, advised, declined, open, overdue and average minutes to accept. |

### Phase 3: Ayushman Bharat

| # | Who | Steps | Expected |
|---|---|---|---|
| 3.1 | State admin | Network: tick "Empanelled under PM-JAY" on MC, and "Ayushman Arogya Mandir" on the AAM and PHC | The Ayushman Bharat column shows "PM-JAY empanelled" or "AAM". |
| 3.2 | CHO (AAM) | New referral to the DH (Obstetrics): AAM package "Care in pregnancy and childbirth", PM-JAY "beneficiary", with **no** PM-JAY ID | Send is disabled and the message asks for the PM-JAY ID. |
| 3.3 | CHO | Enter a PM-JAY ID and send | Saved. The referral shows the package, and PM-JAY as beneficiary with the ID, checked by the CHO at that time. |
| 3.4 | DH specialist | Advise with "Recommend transfer" | The "Transfer and PM-JAY" card lists DH (not empanelled) and MC (empanelled), with "Nearest empanelled: Govt Medical College". |
| 3.5 | Arogya Mitra (DH) | PM-JAY cover › Update › Not a beneficiary › Save | Status changes; the ID is cleared. The timeline shows "PMJAY status recorded". |
| 3.6 | Teleconsult doctor (MC) | In a Phase 1 consult room, set the AAM service package to "Non-communicable diseases" (also works after ending) | Saved ("Service package saved"). |
| 3.7 | State admin | Dashboard | Facilities show "Ayushman Arogya Mandir" under the AAM name, with Referrals sent. The "AAM service packages" table shows the counts. |
| 3.8 | Doctor at AAM (with `patient.history.view`) | Open the patient's clinical history | Shows "Teleconsultation referral … to District Hospital" and "Specialist advice (…) from Dr. … — referral TR-…". |
| 3.9 | ABDM user at AAM (ABDM set to MOCK in integration settings; patient's ABHA linked) | On the patient's ABDM care-context screen, click Refresh | A care context "Teleconsultation advice, <date> — Specialist advice …" appears (type OP consultation) and can be linked to the ABHA. |
| 3.10 | Teleconsult doctor | Patient history of the Phase 1 patient | Shows "Video teleconsultation with Dr. … (TS-…)". |

### Phase 4: store-and-forward

Have ready: an ECG as PDF, a phone photo (JPG) of an X-ray, and one file that is too large (over 4 MB) or of the
wrong type (for example a .docx).

| # | Who | Steps | Expected |
|---|---|---|---|
| 4.1 | Medical officer (PHC) | New referral to the DH, Cardiology, Routine, **Store-and-forward**. Open it. | The referral page shows "Files for the specialist" with an upload box. |
| 4.2 | MO | Choose "ECG tracing", note "12-lead, 25 mm/s", time taken; upload the ECG PDF | "File attached". The file is listed with the note and time; status "Not reviewed". The list page shows "1 file". |
| 4.3 | MO | Upload the .docx, then the oversized file | Both are refused before upload, with a clear message about the type or size. |
| 4.4 | MO | Upload an X-ray photo by mistake, then remove it (bin icon) | Removed; the timeline shows "File removed". |
| 4.5 | Specialist 1 (DH) | Incoming list | The row shows "1 file · 1 to review". |
| 4.6 | Specialist 1 | Open the ECG (eye icon), then download it | Opens in a new tab or downloads. The audit log has "TELE_FILE_VIEWED". |
| 4.7 | Specialist 3 (MC) | Paste the file's address, or open the referral | Not found: the MC does not hold this referral. |
| 4.8 | Specialist 1 | Review the ECG: "Sinus rhythm, frequent VPCs" | The finding is shown with the name and time. The referral becomes Accepted and assigned to Specialist 1; the to-review count is 0. |
| 4.9 | MO | Try to remove the reviewed ECG | No bin icon; the API refuses with "the specialist has reviewed this file". |
| 4.10 | Specialist 1 | Ask for more information: "Please send chest X-ray and serum potassium" | The PHC gets a notification. In the outgoing list the referral shows "Specialist asked a question". |
| 4.11 | MO | Attach the X-ray, then Reply: "X-ray attached; potassium 3.1" | The question card shows it was answered. Specialist 1 is notified. The timeline shows the question and the reply. |
| 4.12 | Specialist 1 | Review the X-ray, then send Advice | Status Advised. Adding files afterwards is no longer offered. |
| 4.13 | MO + Specialist 1 | New store-and-forward referral with a photo; Specialist 1 escalates it to the MC | Specialist 3 (MC) can open the photo; Specialist 1 (DH) no longer can. |
| 4.14 | Anyone | Log in as a DH user and open `/api/v1/files/<fileId>/content` directly (file id from the browser's network tab) | Refused: these files open only through the referral. |

### Negative and security checks (all phases)

- A user of another organisation cannot open any referral or session URL; they get Not found.
- A user without `appointment.consult` sees no Accept, Advise or Join buttons. Calling the API directly returns 403.
- Each join link is personal: open it in a private window as a different MOMS user (option B). Jitsi should refuse,
  or show the original user's name.
- Every action leaves a row in the audit log (audit-service): referral requested, accepted, advised, escalated,
  PM-JAY recorded, and so on.

## 4. Known limits (not bugs)

- **Notifications** use the generic "worklist item" and "task assigned" types. Teleconsultation SMS and WhatsApp
  texts need templates in notification-service.
- **PM-JAY status is recorded by staff.** It is not checked online: live checks on the NHA beneficiary system need
  the state's PM-JAY onboarding and credentials.
- **Store-and-forward files** are images (JPG, PNG, WebP) and PDFs up to the file store's medical-document limit
  (4 MB by default, set in the file settings). DICOM and direct ECG-machine feeds are not included.
- **ABDM content:** the document shared through ABDM carries the summary line (who advised, from where). The full
  advice text stays in MOMS, like other MOMS care contexts today.
