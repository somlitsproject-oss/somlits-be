-- Values the BRS states. Target days are proposals for MoLFR to confirm (working days, SOMRELAY table).
INSERT INTO platform.setting_definition VALUES
 ('approval.A1.sla-days','INTEGER','3','1','30','NATIONAL','Working days to decide an owner registration'),
 ('approval.A2.sla-days','INTEGER','5','1','30','NATIONAL','Working days to decide a business account'),
 ('approval.A3.sla-days','INTEGER','2','1','30','NATIONAL','Working days to decide a staff account'),
 ('approval.A4.sla-days','INTEGER','5','1','30','NATIONAL','Working days to decide a duplicate owner'),
 ('match.cutoff.case','INTEGER','70','1','100','NATIONAL','Match score that opens a duplicate case'),
 ('match.cutoff.warning','INTEGER','50','1','100','NATIONAL','Match score that warns the officer');
