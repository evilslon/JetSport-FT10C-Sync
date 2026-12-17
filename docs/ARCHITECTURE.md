# JetSport FT-10C Sync — Architecture overview

This document describes the current source architecture. It is an orientation guide, not a complete API reference.

## Architectural boundaries

- **Application composition and ownership** (`AppCore`, `AppCoreRegistry`, `AppCoreViewModel`): construct and share repositories, coordinators, event dispatch, and the BLE runtime. `AppCore` is the composition root and does not contain Activity UI logic.
- **BLE runtime and transport** (`ble/`): scan coordination, connection workflow, application-owned GATT session, callback routing, notification subscription, serialized command channel, and lifecycle cleanup.
- **Device profiles** (`device/`): registered device profiles and matching against advertisement and GATT layouts. Advertisement/name filtering is a discovery aid; GATT profile matching is authoritative before model-specific workflows.
- **Protocol** (`protocol/`): packet decoding and history parsing, independent of UI and persistence.
- **Synchronization** (`sync/`, plus BLE command coordinators): state and workflows for time, battery, and history synchronization.
- **Data** (`data/` and `MeasurementDatabase`): settings and profile preferences, measurements, active-day/step data, merge policy, and bounded technical diagnostics.
- **Domain** (`domain/`): activity calculation rules.
- **Presentation** (`presentation/` and Activity/Compose host): screen state, ViewModels, screen controllers, UI, lifecycle coordination, and routing of user actions.

## Runtime ownership

`AppCoreRegistry` provides the process-level `AppCore` identity. `MainActivity` requests and binds to `Ft10cBleForegroundService`; the service adopts the core and its application-owned BLE runtime for the active session. The service is promoted to connected-device foreground mode before the GATT connection attempt. Activity recreation does not itself own or replace the GATT session.

Scanning is Activity/UI initiated and coordinated by `Ft10cScanCoordinator`. The connected GATT runtime and its callback graph are owned by `AppCore` and handed to the foreground service for session lifetime/cleanup responsibility. The service has an unbound grace period to avoid retiring the core during brief binding gaps; when no Activity is bound and no GATT session remains, it can stop.

## BLE discovery and connection flow

1. UI initiates scanning. Scan results are filtered to FT-10C name candidates; advertisement UUID/profile information may help classify candidates.
2. A selected device is connected through the session controller/GATT client.
3. GATT services are discovered and matched against registered device profiles. GATT layout—not the advertised name or address—is the model-profile confirmation.
4. The matching notification characteristic is locally enabled and its CCCD write is requested. The connection workflow waits for the descriptor-write callback. Subscription failure or timeout withholds dependent workflow.
5. After subscription confirmation, the connection workflow schedules profile transfer, eligible automatic time synchronization, history retrieval, and battery retrieval according to current state and settings.
6. Notifications are routed through the callback router to the notification coordinator and stateless decoder. Decoded events are persisted or sent to UI through the event dispatcher.

## Command and session reliability

- `Ft10cGattCommandChannel` and `Ft10cCommandQueue` serialize characteristic writes and associate queue completion with Android write callbacks.
- The queue uses a bounded write-callback timeout. After a timeout, it blocks further queued writes until a new connection resets it, avoiding continued writes into an uncertain GATT operation state.
- Callback routing checks the current GATT identity to ignore stale callbacks from replaced sessions.
- Transport and session lifecycle coordinators cancel scheduled work, queued operations, retry state, and incomplete history work during replacement/disconnect.
- Connection/discovery deadlines and notification-subscription timeout are bounded.

## Notification handling and persistence

Notification decoding is separated from persistence and presentation. `Ft10cNotificationCoordinator` handles decoded live steps, history packets, battery, HR, BP, and phone-finder events. Measurements and step data are written through `MeasurementRepository`; UI-facing events are dispatched independently of Activity lifetime.

Step history is staged as a session and committed only when a valid completion marker is received. Incomplete or invalid transfers do not replace previously stored history. Live B1 step totals and B2 history are reconciled through the step-history merge policy, which protects newer live values. HR and BP readings are stored locally; dashboard and History queries are independent repository operations.

`MeasurementRepository` serializes database operations on a dedicated worker and returns results through its callback executor. The database stores measurements and hourly step data. The technical log is persisted and bounded to 750 records and 384 KiB; older entries are removed automatically.

## Synchronization

Time synchronization uses profile/time command coordination and session state, with automatic synchronization controlled by settings and connection workflow. Battery synchronization is coordinated with retries and persisted response information. Step-history synchronization has a staged session, completion validation, and timeout; an incomplete transfer is discarded while existing stored history is retained. The app does not depend on manufacturer authentication servers.

## Presentation and event/state model

Compose UI and screen controllers consume state and UI events; BLE runtime code does not retain Activity references. The shared BLE event dispatcher carries transient events, while durable values needed after UI recreation are restored from repositories/settings or shared application state. Dashboard and History ViewModels use repository boundaries rather than UI-owned database access. User actions are routed through presentation coordinators/controllers.

## Testing and verification boundaries

JVM unit tests cover isolated decoders, parsers, state/merge policies, command queue behavior, lifecycle coordinators, calculations, and presentation logic. They do not prove Android framework behavior or hardware interoperability. Real-device tests are still required for Bluetooth permissions, scan/connect behavior, GATT service and CCCD operations, bracelet command behavior, foreground-service/lifecycle behavior, and measurement/history synchronization.

This overview reflects source structure and responsibilities; it should not be read as claiming that every end-to-end hardware workflow is covered by automated tests.
