-- auth never allows more than 5 tries (FR-UR-55), so settings must not accept more
UPDATE platform.setting_definition SET max_value = '5'
WHERE key IN ('auth.pin.max-attempts', 'auth.otp.max-attempts');
