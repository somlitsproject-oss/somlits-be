-- Offline work limits (FR-UR-46, FR-UR-98, DEV-09). The numbers are proposals for MoLFR to confirm.
INSERT INTO platform.setting_definition VALUES
 ('sync.warn-hours','INTEGER','24','1','168','NATIONAL','Hours without sync before the tablet warns'),
 ('sync.remind-days','INTEGER','7','1','30','NATIONAL','Days without sync before the supervisor is told'),
 ('sync.block-days','INTEGER','14','1','60','NATIONAL','Days without sync before the tablet stops new work'),
 ('sync.min-app-version','INTEGER','0','0','1000000','NATIONAL','Oldest app version that may upload'),
 ('sync.list-age.medicine-days','INTEGER','7','1','30','NATIONAL','Days a medicine list may be used offline'),
 ('sync.list-age.other-days','INTEGER','30','1','90','NATIONAL','Days other lists may be used offline');
