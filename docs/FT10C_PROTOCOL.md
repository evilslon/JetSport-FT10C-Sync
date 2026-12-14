# JetSport FT-10C protocol notes

Protocol details below are based on captured BLE traffic, the original My JetSport application, the current JetSport FT-10C Sync implementation, and controlled tests on a physical FT-10C. This is a reverse-engineering note, not an official specification.

Byte positions in tables are **1-based** unless explicitly stated otherwise. Multibyte integers are identified as big-endian where confirmed. A field's transmitted value can be known even when its firmware-level meaning is not.

Confidence labels:
- **Confirmed** — directly observed in captures or repeatable physical-device tests, or directly defined by the current encoder/parser.
- **Source-derived** — value/layout reproduced from original application source or the current application implementation; not every field has an independently established device-side meaning.
- **Unresolved** — observed value or behavior exists, but semantic interpretation is not established.
- **Not demonstrated** — tested on the FT-10C without an observable response; this is not proof that every firmware/hardware revision lacks the feature.

## Observed GATT identifiers

| Item | UUID / value | Notes |
|---|---|---|
| FT-10C service | `000055ff-0000-1000-8000-00805f9b34fb` | Service used by the app |
| Write characteristic | `000033f1-0000-1000-8000-00805f9b34fb` | Outbound protocol commands |
| Notification characteristic | `000033f2-0000-1000-8000-00805f9b34fb` | Device notifications |
| CCCD | `0x2902` | Notification subscription descriptor |
| Auxiliary characteristic | `0000ff02-0000-1000-8000-00805f9b34fb` | Auxiliary payload channel; meaning not fully established |
| Battery Service | `0x180F` | Standard GATT battery service |
| Battery Level | `0x2A19` | Standard GATT battery level; proved unreliable on the tested FT-10C |

The application identifies a supported device by the expected GATT service/characteristic layout, not merely by its advertised Bluetooth name or address.

## General packet conventions

- Commands described below are written to characteristic `0x33F1`; notifications are received on `0x33F2`, unless stated otherwise.
- Hex bytes are shown in transmission order.
- Date fields in the documented time/history packets use a two-byte big-endian year followed by month, day, hour, and (where present) minute/second.
- Do not assume that a byte with the same numeric position has the same meaning in different packet formats. In particular, short `AB` event packets and nine-byte `AB` alarm packets are different layouts.

## Notification packet families

### `A2` — battery response

Observed response pattern: `A2 PP` (two or more bytes accepted by the decoder).

| Byte | Meaning | Confidence |
|---:|---|---|
| 1 | Command/response identifier `A2` | Confirmed |
| 2 | Battery percentage, clamped by the app decoder to 0–100 | Confirmed |
| 3+ | Optional/trailing data; not interpreted by the current decoder | Unresolved |

The app requests battery data by writing the one-byte command `A2`. A valid `A2` response is used as the battery source. The standard GATT Battery Level characteristic `0x180F / 0x2A19` returned 100% while the bracelet display showed a lower charge on the tested device, so it is not treated as authoritative.

### `E5` — heart-rate measurement

Confirmed result pattern: `E5 00 00 RR`.

| Byte | Meaning | Confidence |
|---:|---|---|
| 1 | `E5` measurement family identifier | Confirmed |
| 2–3 | `00 00` in the observed result packet | Confirmed values; semantic role unknown |
| 4 | Heart rate in BPM | Confirmed |

To start a measurement, write `E5 11` to `0x33F1`. An intermediate/control notification may be received before the result. The final notification has the form above. Example: `E5 00 00 59` reports 89 BPM.

### `C7` — blood-pressure measurement

Confirmed result pattern: `C7 00 00 SS DD`.

| Byte | Meaning | Confidence |
|---:|---|---|
| 1 | `C7` measurement family identifier | Confirmed |
| 2–3 | `00 00` in the observed result packet | Confirmed values; semantic role unknown |
| 4 | Systolic pressure | Confirmed |
| 5 | Diastolic pressure | Confirmed |

To start a measurement, write `C7 11` to `0x33F1`. Example: `C7 00 00 78 47` reports 120/71. Intermediate/control notifications may precede the result.

### `B1` — live hourly steps

The decoder accepts an `B1` packet of at least 8 bytes.

| Byte(s) | Meaning | Confidence |
|---:|---|---|
| 1 | `B1` record identifier | Confirmed |
| 2–3 | Year, unsigned 16-bit big-endian | Confirmed |
| 4 | Month (1–12) | Confirmed |
| 5 | Day of month | Confirmed |
| 6 | Hour (0–23) | Confirmed |
| 7–8 | Step total for that date/hour, unsigned 16-bit big-endian | Confirmed |
| 9+ | Trailing bytes; preserved in raw diagnostic log but not decoded | Unresolved |

The count is an absolute total for the specified date/hour. A later update replaces the stored value for the same hour; it is not added to the previous value. Invalid calendar dates or hours are rejected.

### `B2` — step-history records and terminator

Step-history data records are exactly 18 bytes and begin with `B2`.

| Byte(s) | Meaning | Confidence |
|---:|---|---|
| 1 | `B2` record identifier | Confirmed |
| 2–3 | Year, unsigned 16-bit big-endian | Confirmed |
| 4 | Month (1–12) | Confirmed |
| 5 | Day of month | Confirmed |
| 6 | Hour (0–23) | Confirmed |
| 7–8 | Total steps for the hour, unsigned 16-bit big-endian | Confirmed |
| 9 | Run start minute within the hour | Confirmed parser field |
| 10 | Run end minute within the hour | Confirmed parser field |
| 11 | Run duration in minutes | Confirmed parser field |
| 12–13 | Run steps, unsigned 16-bit big-endian | Confirmed |
| 14 | Walk start minute within the hour | Confirmed parser field |
| 15 | Walk end minute within the hour | Confirmed parser field |
| 16 | Walk duration in minutes | Confirmed parser field |
| 17–18 | Walk steps, unsigned 16-bit big-endian | Confirmed |

The activity minute fields are preserved as values from 0 to 59. A zero value is not automatically interpreted as “missing”. The parser checks that run steps plus walk steps do not exceed the total.

The history request is the two-byte command `B2 FA`:

| Byte | Meaning | Confidence |
|---:|---|---|
| 1 | `B2` step-history command family | Confirmed |
| 2 | `FA` request operation | Confirmed request value; internal opcode semantics not independently known |

The transfer ends with `B2 FD`:

| Byte | Meaning | Confidence |
|---:|---|---|
| 1 | `B2` history family | Confirmed |
| 2 | `FD` end-of-transfer marker | Confirmed |
| 3, if present | Trailing byte retained but not interpreted | Unresolved |

The application commits staged records only after the terminator is received. Incomplete transfers are discarded. Repeated date/hour records replace earlier records within the transfer session.

### `E6` — heart-rate history

Request: `E6 FA`.

Data record: 8 bytes.

| Byte(s) | Meaning | Confidence |
|---:|---|---|
| 1 | `E6` HR-history family identifier | Confirmed |
| 2–3 | Year, unsigned 16-bit big-endian | Confirmed |
| 4 | Month (1–12) | Confirmed |
| 5 | Day | Confirmed |
| 6 | Hour (0–23) | Confirmed |
| 7 | Minute (0–59) | Confirmed |
| 8 | Heart-rate value (BPM) | Confirmed parser field |

End marker: `E6 FD`, optionally followed by a byte whose meaning is unresolved. The app requests HR history using exactly `E6 FA`.

### `C8` — blood-pressure history

Request: `C8 FA`.

Data record: 9 bytes.

| Byte(s) | Meaning | Confidence |
|---:|---|---|
| 1 | `C8` BP-history family identifier | Confirmed |
| 2–3 | Year, unsigned 16-bit big-endian | Confirmed |
| 4 | Month (1–12) | Confirmed |
| 5 | Day | Confirmed |
| 6 | Hour (0–23) | Confirmed |
| 7 | Minute (0–59) | Confirmed |
| 8 | Systolic value | Confirmed parser field |
| 9 | Diastolic value | Confirmed parser field |

End marker: `C8 FD`, optionally followed by an uninterpreted trailing byte. The app requests BP history using exactly `C8 FA`. HR and BP history are separate streams and are requested separately.

## Time synchronization (`A3`)

The command is 8 bytes:

`A3 | year-high | year-low | month | day | hour | minute | second`

| Byte(s) | Meaning | Confidence |
|---:|---|---|
| 1 | `A3` time-write identifier | Confirmed |
| 2–3 | Year, unsigned 16-bit big-endian | Confirmed |
| 4 | Month, 1-based (1–12) | Confirmed |
| 5 | Day of month | Confirmed |
| 6 | Hour (0–23, 24-hour form) | Confirmed |
| 7 | Minute (0–59) | Confirmed |
| 8 | Second (0–59) | Confirmed |

The app uses local phone time for automatic synchronization. Manual mode can supply a user-selected date/time. The observed device response echoes the `A3` packet.

## Display preferences (`A0`)

The SDK-derived command layout is three bytes:

`A0 | unit-system | time-format`

| Byte | Value | Meaning | Confidence |
|---:|---:|---|---|
| 1 | `A0` | Display-preferences command identifier | Source-derived |
| 2 | `01` | Metric measurement system | Source-derived; a complete three-byte metric-setting packet has not been independently confirmed on the FT-10C |
| 2 | `02` | Imperial measurement system | Source-derived; physical switching to imperial units has not been confirmed |
| 3 | `01` | 24-hour time display | Source-derived and physically confirmed |
| 3 | `02` | 12-hour time display | Source-derived and physically confirmed |

### Physical FT-10C tests

The following complete three-byte packets were written to `0x33F1`:

- `A0 01 02` changed the displayed time from 15:54 to 03:54 (12-hour format).
- `A0 01 01` restored the display from 03:54 to 15:54 (24-hour format).

These tests confirm byte 3's 12/24-hour setting while keeping byte 2 at `01` (metric). Notifications were observed on `0x33F2` during these tests.

Earlier two-byte writes, `A0 01` and `A0 02`, produced notifications `A0 01 00` and `A0 02 00` respectively, but did not visibly change the bracelet screen. These incomplete packets do not establish that the metric/imperial setting works. The SDK mapping for byte 2 is documented as source-derived, not as a successful physical FT-10C test.

Do not confuse this display-preferences command with `A3`, which synchronizes the actual date and time.

## User profile synchronization (`A9`)

The current encoder sends a 19-byte packet:

`A9 00 HH WW-hi WW-lo 05 00 00 27 10 01 FE 00 AGE SEX 00 01 00 00`

| Byte | Meaning / transmitted value | Confidence |
|---:|---|---|
| 1 | `A9` profile command identifier | Confirmed |
| 2 | `00` | Source-derived; role unresolved |
| 3 | Height in centimetres (one byte) | Confirmed by encoder/input constraints |
| 4–5 | Weight in kilograms, unsigned 16-bit big-endian | Confirmed by encoder |
| 6 | Screen-on duration / screen timeout in seconds. `05` = 5 seconds; `0A` = 10 seconds | **Physically confirmed** on the tested FT-10C |
| 7–8 | `00 00` | Source-derived constants; roles unresolved |
| 9–10 | `27 10` | Big-endian value `10000`; likely daily step goal, based on the original app's packet value and its position in the profile packet. The field's purpose remains **provisional**; independent physical confirmation of goal-trigger behavior is not established |
| 11 | Wrist-raise screen wake: `00` disables automatic screen wake; `01` enables it | **Physically confirmed** on the tested FT-10C |
| 12 | `FE` | Source-derived constant; role unresolved |
| 13 | `00` | Source-derived constant; role unresolved |
| 14 | Age in years (one byte) | Confirmed by encoder/input constraints |
| 15 | Sex: `01` male, `02` female | Confirmed by encoder mapping |
| 16–19 | `00 01 00 00` | Source-derived constants; roles unresolved |

The current encoder validates height 100–230 cm, weight 25–250 kg, and age 5–100 years. An `A9 00` response has been observed. The table documents what the application transmits; it does not claim that every constant/reserved byte has a decoded firmware meaning.

### Physically tested A9 settings and tentative step-goal field

Controlled writes to the physical FT-10C changed one field at a time:

- **Byte 6 — screen timeout:** changing `05` to `0A` changed the screen-on duration from 5 to 10 seconds. This is a physical-device observation.
- **Byte 11 — wrist-raise wake:** `00` disabled automatic screen wake when the wrist was raised; `01` enabled it. This behavior was physically confirmed.
- **Bytes 9–10 — probable step goal:** `27 10` is the unsigned 16-bit big-endian value 10000. Its location/value strongly suggest a step-goal setting, but this semantic assignment is still **tentative**. A previous test using a goal value of 1000 did not produce an observed goal notification; that test does not conclusively establish whether the field is or is not the goal.

Other A9 fields should not be assigned meanings solely from their constant values. In particular, changing byte 16 from `00` to `01` and byte 17 from `01` to `00` produced no visible change on the tested device; their roles remain unresolved.

## Alarms and vibration (`AB`)

The `AB` identifier is used by more than one packet shape. Do not treat the short event packet and the alarm-setting packet as a single fixed-length structure.

### Nine-byte alarm-setting packet

The original My JetSport source, captured HCI traffic, and the current app encoder use a 9-byte alarm packet:

`AB | day-mask | hour | minute | enabled | vibration-time | repeat-count | parameter | slot`

| Byte | Meaning | Confidence |
|---:|---|---|
| 1 | `AB` alarm command identifier | Confirmed |
| 2 | Weekday bitmask (see below) | Confirmed |
| 3 | Hour (0–23) | Confirmed |
| 4 | Minute (0–59) | Confirmed |
| 5 | `02` when enabled; `00` when disabled | Observed state value; exact state enumeration not established |
| 6 | Vibration/pause phase-duration parameter; enabled app value `0A` | Physical vibration behavior confirmed for this field in short-event tests; exact generalization to alarm firmware path inferred from matching packet behavior and test |
| 7 | Repetition count; enabled app value `02` in alarm packets | Confirmed as vibration-cycle count in short-event tests; alarm payload itself retains the source-defined value `02` |
| 8 | `00` in observed alarm packets | Unresolved |
| 9 | Alarm slot number: `01`, `02`, or `03` | Confirmed |

**Important byte-numbering note:** Alarm byte 6 is the fifth payload value after the initial `AB` byte only when counting the entire packet from 1. In this document's 1-based table it is the `vibration-time` field at byte 6. The current encoder constructs: `AB mask hour minute 02 0A 02 00 slot`.

Example enabled alarm packets captured from the original app:

- Slot 1, Monday, 07:13: `AB 02 07 0D 02 0A 02 00 01`
- Slot 2, Wednesday + Friday, 08:26: `AB 28 08 1A 02 0A 02 00 02`
- Slot 3, Saturday + Sunday, 09:41: `AB 41 09 29 02 0A 02 00 03`

A disabled slot 2 packet was observed as `AB 28 08 1A 00 00 00 00 02`. The time, weekday mask, and slot remain; the configuration block is zeroed.

#### Weekday mask

| Day | Bit | Mask |
|---|---:|---:|
| Sunday | 0 | `01` |
| Monday | 1 | `02` |
| Tuesday | 2 | `04` |
| Wednesday | 3 | `08` |
| Thursday | 4 | `10` |
| Friday | 5 | `20` |
| Saturday | 6 | `40` |

Masks are combined using bitwise OR. Examples: Monday = `02`; Wednesday + Friday = `28`; Saturday + Sunday = `41`; all seven days = `7F`.

The current app handles an enabled alarm with no days selected by sending the current weekday bit (one-time alarm behavior). Disabled alarms retain their stored day mask. This is app behavior, not a separately decoded bracelet response.

### Short `AB` event/vibration packet (8 bytes)

DayDayBand's source uses the following 8-byte packets for event notifications, and the FT-10C physically reacts to the find-bracelet packet:

`AB | event/state | reserved | reserved | mode/value | repeat-count | parameter-1 | parameter-2`

Observed source packets:

| Use in DayDayBand source | Packet |
|---|---|
| Find bracelet | `AB 00 00 00 01 02 07 01` |
| Incoming phone call notification | `AB 00 00 00 01 0A 02 01` |
| SMS notification | `AB 00 00 00 01 05 00 00` |
| QQ/WeChat notification | `AB 00 00 00 01 01 00 00` |
| Clear/stop event | `AB 00 00 00 00 00 00 00` |

The source-level event labels above describe how DayDayBand calls the methods; they do not prove that the FT-10C firmware distinguishes every event type identically.

#### Vibration timing and repetition: physical FT-10C tests

For the tested short-event packets, byte 5 controls the duration of both the vibration phase and the following pause. The tested values support a scale of 0.5 seconds per unit:

| Byte 5 | Observed vibration phase | Observed pause phase | Evidence |
|---:|---:|---:|---|
| `01` | Short pulse | Short pause; not timed precisely | Baseline find-bracelet packet |
| `02` | 1 second | 1 second | Direct FT-10C test |
| `06` | 3 seconds | 3 seconds | Direct FT-10C test |
| `08` | 4 seconds | 4 seconds | Direct FT-10C test |
| `0A` | 5 seconds | 5 seconds | Direct FT-10C test |

Byte 6 controls the number of repeated vibration/pause cycles in the tested short-event packet forms:

- `02` in `AB 00 00 00 01 02 07 01` produced two short vibration pulses.
- `04` in `AB 00 00 00 01 04 00 00` produced four pulses.
- `0A` produced ten vibration activations in a user alarm test; the alarm packet uses `02 0A 02 00` for bytes 5–8.

The half-second scale is an interpretation consistent with all measured values listed above. Other values and boundary behavior have not been exhaustively tested.

In the tested short-event combinations, changing byte 7 among `00`, `02`, and `07`, or byte 8 between `00` and `01`, did not visibly change the vibration result. This does not prove that these bytes are ignored in other event types, packet lengths, or firmware versions.

### Find-phone notification is a separate `D1` flow

The phone finder should not be confused with the `AB` find-bracelet vibration command.

- The DayDayBand source controls its find-phone feature with `D1 0A 00` / `D1 0A 01`.
- The FT-10C sends the two-byte notification `D1 0A` on `0x33F2` when the phone-finder action is triggered.
- The app then starts the phone-side sound/vibration alert. This notification is not an `AB` alarm-slot packet.

## Weather transfer (`CA` / `CB`) — not demonstrated on tested FT-10C

Weather support is present in the original My JetSport and DayDayBand application families, but the tested FT-10C did not show a visible response to the tested two-day weather packet.

### Two-day weather packet (`CA`)

The original My JetSport source constructs a 14-byte packet:

`CA today-code 00 current-temp max-temp min-temp pm25-high pm25-low aqi-high aqi-low tomorrow-code 00 tomorrow-max tomorrow-min`

| Byte | Transmitted value / source field | Confidence |
|---:|---|---|
| 1 | `CA` weather command identifier | Source-derived |
| 2 | Today's weather code | Source-derived |
| 3 | `00` | Source-derived constant; role unresolved |
| 4 | Current temperature | Source-derived |
| 5 | Today's maximum temperature | Source-derived |
| 6 | Today's minimum temperature | Source-derived |
| 7–8 | PM2.5 high/low fields | Source-derived |
| 9–10 | AQI high/low fields | Source-derived |
| 11 | Tomorrow's weather code | Source-derived |
| 12 | `00` | Source-derived constant; role unresolved |
| 13 | Tomorrow's maximum temperature | Source-derived |
| 14 | Tomorrow's minimum temperature | Source-derived |

The field order is recovered from the original app's packet builder; the encoding/scaling of weather codes, temperatures, PM2.5 and AQI is not fully specified here.

Physical FT-10C test packet:

`CA 64 00 14 19 0F 00 00 00 00 65 00 19 0F`

No visible bracelet-screen change and no corresponding notification on `0x33F2` were observed. This is a negative test on the tested device/firmware, not proof that every FT-10C hardware or firmware revision lacks weather support.

### Capability checks and seven-day forecast

DayDayBand checks its saved function-list flags before sending weather:
- `0x0002` — two-day forecast path (`CA`).
- `0x2000` — seven-day forecast path (`CB`).

The two Function List 1 values previously read from this FT-10C were `0x5BC548` and `0x50C548`; neither includes `0x0002` nor `0x2000`. DayDayBand's capability-gated logic would therefore not select either weather path for these values. The original My JetSport path did not expose the same explicit gate in the inspected `setWeather()` flow.

The `CB` seven-day packet layout is not documented here because a complete byte-level specification has not been established.

## Auxiliary channel (`FF02`)

Notifications delivered through characteristic `0000ff02-0000-1000-8000-00805f9b34fb` are retained/forwarded as raw payloads. Their structure and semantics have not been established. Do not assume that all payloads on this characteristic are equivalent to `0x33F2` notifications.

## B1/B2 overlap and database merge policy

B1 is a live absolute hourly total; B2 is a history snapshot with activity breakdown. A B1 notification may arrive while a B2 transfer is in progress. The app records the wall-clock time of each accepted B2 request and each B1 update. When the complete B2 transfer is committed, a B1 total for the same hour is preserved if its notification was received at or after the B2 request began. The B2 run/walk fields are still imported. B1 updates received before the B2 request do not override the subsequent B2 snapshot. Incomplete B2 transfers continue to be discarded.

The timestamp is local merge metadata, not a bracelet-provided protocol field. Unknown B1 trailing bytes and B2 end-marker trailing bytes remain uninterpreted.

## Protocol research status

| Area | Status |
|---|---|
| GATT service / command / notification characteristics | Confirmed |
| Display preferences (`A0`) | 12/24-hour setting physically confirmed; metric/imperial values source-derived, physical unit switch not confirmed |\n| Time synchronization (`A3`) | 8-byte layout documented and used by app |
| Profile synchronization (`A9`) | 19-byte layout documented; screen timeout and wrist-raise wake physically confirmed; bytes 9–10 are a tentative step-goal field; other constants unresolved |
| Battery (`A2`) | Request and response path confirmed; standard Battery Service reading unreliable |
| Heart rate (`E5`) | Start command and result notification documented |
| Blood pressure (`C7`) | Start command and result notification documented |
| Step history (`B2`) | Request, 18-byte record, terminator documented |
| HR history (`E6`) | Request, 8-byte record, terminator documented |
| BP history (`C8`) | Request, 9-byte record, terminator documented |
| Alarm (`AB`, 9-byte form) | Packet fields and weekday mask documented; bytes 5–8 not all semantically resolved |
| Short vibration events (`AB`, 8-byte form) | Timing/repetition tested physically; bytes 7–8 unresolved |
| Find phone (`D1 0A`) | FT-10C notification observed; phone-side alert behavior confirmed |
| Weather (`CA` / `CB`) | Source-derived layouts; no visible CA response on tested FT-10C; CB layout unresolved |
| SpO2 | Investigation paused; no usable FT-10C result notification established |
| Auxiliary `FF02` channel | Raw payload only; semantics unresolved |

## Evidence and implementation boundary

- Packet layouts implemented in the current app are documented from the current source and its tests.
- Alarm weekday masks and alarm slot numbering are supported by original-app HCI captures and controlled configuration comparisons.
- Vibration phase timing and repetition behavior are supported by physical tests on the user's FT-10C. Do not generalize untested byte values or packet contexts.
- Profile/weather constants are documented as transmitted values where their semantic role is unknown.
- A negative physical test does not establish universal device/firmware incapability.
- This document describes the protocol as currently understood; it does not imply that every listed source-derived field has been independently confirmed on the bracelet.
