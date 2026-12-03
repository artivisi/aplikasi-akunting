-- Issue #65: one open (unacknowledged, unresolved) alert event per rule.
-- last_seen_at: last evaluation at which the condition still held.
-- resolved_at: evaluation at which the condition no longer held.
ALTER TABLE alert_events ADD COLUMN last_seen_at TIMESTAMP;
ALTER TABLE alert_events ADD COLUMN resolved_at TIMESTAMP;

-- Merge the daily duplicates created by the former 24h dedup window: the oldest open event of a
-- rule keeps its triggered_at and takes severity, message and details of the newest one;
-- last_seen_at becomes the newest one's triggered_at. The other open events are removed.
WITH open_events AS (
    SELECT id, id_alert_rule,
           ROW_NUMBER() OVER (PARTITION BY id_alert_rule ORDER BY triggered_at ASC, id ASC) AS rn_first,
           ROW_NUMBER() OVER (PARTITION BY id_alert_rule ORDER BY triggered_at DESC, id DESC) AS rn_last
    FROM alert_events
    WHERE acknowledged_at IS NULL
)
UPDATE alert_events target
SET severity = latest.severity,
    message = latest.message,
    details = latest.details,
    last_seen_at = latest.triggered_at
FROM open_events first_open
JOIN open_events last_open ON last_open.id_alert_rule = first_open.id_alert_rule AND last_open.rn_last = 1
JOIN alert_events latest ON latest.id = last_open.id
WHERE target.id = first_open.id AND first_open.rn_first = 1;

WITH open_events AS (
    SELECT id,
           ROW_NUMBER() OVER (PARTITION BY id_alert_rule ORDER BY triggered_at ASC, id ASC) AS rn_first
    FROM alert_events
    WHERE acknowledged_at IS NULL
)
DELETE FROM alert_events e
USING open_events o
WHERE e.id = o.id AND o.rn_first > 1;

UPDATE alert_events SET last_seen_at = triggered_at WHERE last_seen_at IS NULL;
ALTER TABLE alert_events ALTER COLUMN last_seen_at SET NOT NULL;

CREATE UNIQUE INDEX uk_alert_events_open_rule ON alert_events(id_alert_rule)
    WHERE acknowledged_at IS NULL AND resolved_at IS NULL;
