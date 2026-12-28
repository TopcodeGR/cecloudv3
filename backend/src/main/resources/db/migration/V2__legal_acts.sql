-- Legal acts known to the legacy app (table `directive`). Names are printed on declarations and are kept
-- exactly as the legacy app stored them (including double spaces) so that issued declarations render the same.
-- A new legal act = a new migration with its row + a declaration template file in resources/rules/declarations.
insert into legal_act (code, name, declaration_kind, sort_order, legacy_directive_id) values
    ('MR_2023_1230',     'Machinery Regulation  MR 2023/1230 EU',                              'CONFORMITY',    10, 1),
    ('MR_2023_1230_DOI', 'Machinery Regulation  Declaration of incorporation 2023/1230 EU',    'INCORPORATION', 20, 9),
    ('MD_2006_42',       'Machinery Directive  MD 2006/42 EE',                                 'CONFORMITY',    30, 2),
    ('LVD_2014_35',      'Low Voltage Directive  2014/35  EU',                                 'CONFORMITY',    40, 3),
    ('EMC_2014_30',      'EMC Directive 2014/30 EU',                                           'CONFORMITY',    50, 4),
    ('RED_2014_53',      'Radio Equipment Directive 2014/53 EU',                               'CONFORMITY',    60, 5),
    ('ROHS_2011_65',     'RohS Directive 2011/65 EU',                                          'CONFORMITY',    70, 6),
    ('GPSR_2023_988',    'GPS Regulation 2023/988 EU',                                         'CONFORMITY',    80, 7),
    ('TSD_2009_48',      'TOYS SAFETY Directive 2009/48 EU',                                   'CONFORMITY',    90, 8),
    ('PPWR_2025_40',     'PPWR 2025/40 EU Packaging and Packaging waste',                      'CONFORMITY',   100, 10);
