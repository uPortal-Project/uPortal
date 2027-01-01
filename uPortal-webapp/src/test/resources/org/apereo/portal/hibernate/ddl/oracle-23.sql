-- PortalDb create
alter table if exists UP_DLM_EVALUATOR_PAREN add constraint FK_UP_DLM_EVALUATOR_PAREN__CHILD_EVAL_ID foreign key (CHILD_EVAL_ID) references UP_DLM_EVALUATOR
alter table if exists UP_DLM_EVALUATOR_PAREN add constraint FK_UP_DLM_EVALUATOR_PAREN__PAREN_EVAL_ID foreign key (PAREN_EVAL_ID) references UP_DLM_EVALUATOR
alter table if exists UP_PAGS_GROUP_MEMBERS add constraint FK_UP_PAGS_GROUP_MEMBERS__PAGS_GROUP_ID foreign key (PAGS_GROUP_ID) references UP_PAGS_GROUP
alter table if exists UP_PAGS_GROUP_MEMBERS add constraint FK_UP_PAGS_GROUP_MEMBERS__PAGS_GROUP_MEMBER_ID foreign key (PAGS_GROUP_MEMBER_ID) references UP_PAGS_GROUP
alter table if exists UP_PAGS_TEST add constraint FK_UP_PAGS_TEST__PAGS_TEST_GROUP_ID foreign key (PAGS_TEST_GROUP_ID) references UP_PAGS_TEST_GROUP
alter table if exists UP_PAGS_TEST_GROUP add constraint FK_UP_PAGS_TEST_GROUP__PAGS_GROUP_ID foreign key (PAGS_GROUP_ID) references UP_PAGS_GROUP
alter table if exists UP_PERMISSION_ACTIVITY add constraint FK_UP_PERMISSION_ACTIVITY__OWNER_ID foreign key (OWNER_ID) references UP_PERMISSION_OWNER
alter table if exists UP_PERSON_ATTR add constraint FK_UP_PERSON_ATTR__USER_DIR_ID foreign key (USER_DIR_ID) references UP_PERSON_DIR
alter table if exists UP_PERSON_ATTR_VALUES add constraint FK_UP_PERSON_ATTR_VALUES__ATTR_ID foreign key (ATTR_ID) references UP_PERSON_ATTR
alter table if exists UP_PORTLET_COOKIES add constraint FK_UP_PORTLET_COOKIES__PORTAL_COOKIE_ID foreign key (PORTAL_COOKIE_ID) references UP_PORTAL_COOKIES
alter table if exists UP_PORTLET_COOKIES add constraint FK_UP_PORTLET_COOKIES__portalCookie_PORTAL_COOKIE_ID foreign key (portalCookie_PORTAL_COOKIE_ID) references UP_PORTAL_COOKIES
alter table if exists UP_PORTLET_DEF add constraint FK_UP_PORTLET_DEF__PORTLET_PREFS_ID foreign key (PORTLET_PREFS_ID) references UP_PORTLET_PREFS
alter table if exists UP_PORTLET_DEF add constraint FK_UP_PORTLET_DEF__PORTLET_TYPE_ID foreign key (PORTLET_TYPE_ID) references UP_PORTLET_TYPE
alter table if exists UP_PORTLET_DEF_MDATA add constraint FK_UP_PORTLET_DEF_MDATA__PORTLET_ID foreign key (PORTLET_ID) references UP_PORTLET_DEF
alter table if exists UP_PORTLET_DEF_PARAM add constraint FK_UP_PORTLET_DEF_PARAM__PORTLET_DEF_ID foreign key (PORTLET_DEF_ID) references UP_PORTLET_DEF
alter table if exists UP_PORTLET_ENT add constraint FK_UP_PORTLET_ENT__PORTLET_DEF_ID foreign key (PORTLET_DEF_ID) references UP_PORTLET_DEF
alter table if exists UP_PORTLET_ENT add constraint FK_UP_PORTLET_ENT__PORTLET_PREFS_ID foreign key (PORTLET_PREFS_ID) references UP_PORTLET_PREFS
alter table if exists UP_PORTLET_ENT__STATES add constraint FK_UP_PORTLET_ENT__STATES__PORTLET_ENT_ID foreign key (PORTLET_ENT_ID) references UP_PORTLET_ENT
alter table if exists UP_PORTLET_ENT__STATES add constraint FK_UP_PORTLET_ENT__STATES__STYLESHEET_DESCRIPTOR_ID foreign key (STYLESHEET_DESCRIPTOR_ID) references UP_SS_DESC
alter table if exists UP_PORTLET_LIFECYCLE add constraint FK_UP_PORTLET_LIFECYCLE__PORTLET_DEF_ID foreign key (PORTLET_DEF_ID) references UP_PORTLET_DEF
alter table if exists UP_PORTLET_LIST_ITEM add constraint FK_UP_PORTLET_LIST_ITEM__LIST_ID foreign key (LIST_ID) references UP_PORTLET_LIST
alter table if exists UP_PORTLET_PREF add constraint FK_UP_PORTLET_PREF__PORTLET_PREFS_ID foreign key (PORTLET_PREFS_ID) references UP_PORTLET_PREFS
alter table if exists UP_PORTLET_PREF_VALUES add constraint FK_UP_PORTLET_PREF_VALUES__PORTLET_PREF_ID foreign key (PORTLET_PREF_ID) references UP_PORTLET_PREF
alter table if exists UP_PORTLET_RATING add constraint FK_UP_PORTLET_RATING__PORTLET_ID foreign key (PORTLET_ID) references UP_PORTLET_DEF
alter table if exists UP_SS_DESC_LAY_ATTR add constraint FK_UP_SS_DESC_LAY_ATTR__SS_DESC_ID foreign key (SS_DESC_ID) references UP_SS_DESC
alter table if exists UP_SS_DESC_LAY_ATTR_ELMS add constraint FK_UP_SS_DESC_LAY_ATTR_ELMS__ATTR_ID foreign key (ATTR_ID) references UP_SS_DESC_LAY_ATTR
alter table if exists UP_SS_DESC_OUTPUT_PROP add constraint FK_UP_SS_DESC_OUTPUT_PROP__SS_DESC_ID foreign key (SS_DESC_ID) references UP_SS_DESC
alter table if exists UP_SS_DESC_PARAM add constraint FK_UP_SS_DESC_PARAM__SS_DESC_ID foreign key (SS_DESC_ID) references UP_SS_DESC
alter table if exists UP_SS_USER_PREF add constraint FK_UP_SS_USER_PREF__UP_SS_DESCRIPTOR_ID foreign key (UP_SS_DESCRIPTOR_ID) references UP_SS_DESC
alter table if exists UP_SS_USER_PREF_LAY_ATTR add constraint FK_UP_SS_USER_PREF_LAY_ATTR__SS_USER_PREF_ID foreign key (SS_USER_PREF_ID) references UP_SS_USER_PREF
alter table if exists UP_SS_USER_PREF_LAY_ATTR_VAL add constraint FK_UP_SS_USER_PREF_LAY_ATTR_VAL__UP_SS_USER_PREF_LAY_ATTR_ID foreign key (UP_SS_USER_PREF_LAY_ATTR_ID) references UP_SS_USER_PREF_LAY_ATTR
alter table if exists UP_SS_USER_PREF_OUTPUT_PROP add constraint FK_UP_SS_USER_PREF_OUTPUT_PROP__SS_USER_PREF_ID foreign key (SS_USER_PREF_ID) references UP_SS_USER_PREF
alter table if exists UP_SS_USER_PREF_PARAM add constraint FK_UP_SS_USER_PREF_PARAM__SS_USER_PREF_ID foreign key (SS_USER_PREF_ID) references UP_SS_USER_PREF
alter table if exists UP_TENANT_ATTRIBUTES add constraint FK_UP_TENANT_ATTRIBUTES__TENANT_ID foreign key (TENANT_ID) references UP_TENANT
create index IDX_MESSAGE__CODE on UP_MESSAGE (CODE)
create index IDX_MESSAGE__LOCALE on UP_MESSAGE (LOCALE)
create index IDX_PORTLET_DEF__TITLE on UP_PORTLET_DEF (PORTLET_TITLE)
create index IDX_SS_USER_PREF_ID on UP_SS_USER_PREF_LAY_ATTR (SS_USER_PREF_ID)
create index IDX_UPP_PREFS_ID on UP_PORTLET_PREF (PORTLET_PREFS_ID)
create index IDX_UP_PERSON_ATTR__USER_DIR on UP_PERSON_ATTR (USER_DIR_ID)
create index IDX_UP_PORTLET_ENT__UP_USER on UP_PORTLET_ENT (USER_ID)
create index IDX_UP_PRTLT_CKS_EXP on UP_PORTLET_COOKIES (EXPIRES)
create index IDX_UP_PRTL_CK_EXP on UP_PORTAL_COOKIES (EXPIRES)
create sequence UP_DLM_EVALUATOR_SEQ start with 1 increment by 1
create sequence UP_MESSAGE_SEQ start with 1 increment by 5
create sequence UP_MUTEX_SEQ start with 1 increment by 1
create sequence UP_PAGS_GROUP_SEQ start with 1 increment by 5
create sequence UP_PAGS_TEST_GROUP_SEQ start with 1 increment by 5
create sequence UP_PAGS_TEST_SEQ start with 1 increment by 5
create sequence UP_PERMISSION_ACTIVITY_SEQ start with 1 increment by 5
create sequence UP_PERMISSION_OWNER_SEQ start with 1 increment by 1
create sequence UP_PERSON_ATTR_SEQ start with 1 increment by 10
create sequence UP_PERSON_DIR_SEQ start with 1 increment by 5
create sequence UP_PORTAL_COOKIES_SEQ start with 1 increment by 100
create sequence UP_PORTLET_COOKIES_SEQ start with 1 increment by 5
create sequence UP_PORTLET_DEF_PARAM_SEQ start with 1 increment by 5
create sequence UP_PORTLET_DEF_SEQ start with 1 increment by 5
create sequence UP_PORTLET_ENT_SEQ start with 1 increment by 10
create sequence UP_PORTLET_LIFECYCLE_SEQ start with 1 increment by 5
create sequence UP_PORTLET_PREFS_SEQ start with 1 increment by 10
create sequence UP_PORTLET_PREF_SEQ start with 1 increment by 10
create sequence UP_PORTLET_TYPE_SEQ start with 1 increment by 1
create sequence UP_PROFILE_SELECTION_SEQ start with 1 increment by 1
create sequence UP_SS_DESC_LAY_ATTR_SEQ start with 1 increment by 5
create sequence UP_SS_DESC_OUTPUT_PROP_SEQ start with 1 increment by 5
create sequence UP_SS_DESC_PARAM_SEQ start with 1 increment by 5
create sequence UP_SS_DESC_SEQ start with 1 increment by 5
create sequence UP_SS_USER_PREF_LAY_ATTR_SEQ start with 1 increment by 5
create sequence UP_SS_USER_PREF_SEQ start with 1 increment by 5
create sequence UP_TENANT_SEQ start with 1 increment by 1
create sequence UP_VERSION_SEQ start with 1 increment by 1
create table UP_DLM_EVALUATOR (EVALUATOR_TYPE varchar2(31 char) not null, EVALUATOR_ID number(19,0) not null, ENTITY_VERSION number(19,0) not null, DESCRIPTION varchar2(255 char), FRAGMENT_NAME varchar2(255 char), OWNER_ID varchar2(255 char), PRECEDENCE binary_double, ATTRIBUTE_MODE number(10,0), ATTRIBUTE_NAME varchar2(255 char), ATTRIBUTE_VALUE varchar2(255 char), EVALUATOR_MODE number(10,0), GROUP_KEY varchar2(255 char), GROUP_NAME varchar2(255 char), PROFILE_FNAME varchar2(255 char), PAREN_TYPE number(10,0), primary key (EVALUATOR_ID))
create table UP_DLM_EVALUATOR_PAREN (PAREN_EVAL_ID number(19,0) not null, CHILD_EVAL_ID number(19,0) not null, EVAL_INDEX number(10,0) not null, primary key (PAREN_EVAL_ID, EVAL_INDEX), constraint UK_UP_DLM_EVALUATOR_PAREN__CHILD_EVAL_ID unique (CHILD_EVAL_ID))
create table UP_JGROUPS_AUTH (SERVICE_NAME varchar2(100 char) not null, RANDOM_TOKEN varchar2(4000 char), primary key (SERVICE_NAME))
create table UP_MESSAGE (ID number(19,0) not null, CODE varchar2(128 char) not null, LOCALE varchar2(64 char) not null, VALUE varchar2(1024 char) not null, primary key (ID), constraint UK_UP_MESSAGE__CODE_LOCALE unique (CODE, LOCALE))
create table UP_MUTEX (MUTEX_ID number(19,0) not null, ENTITY_VERSION number(19,0) not null, LOCK_UPDATE timestamp(6) not null, LOCK_END timestamp(6) not null, LOCK_START timestamp(6) not null, LOCKED boolean not null, MUTEX_NAME varchar2(200 char) not null, PREV_SERVER_ID varchar2(200 char), SERVER_ID varchar2(200 char), primary key (MUTEX_ID), constraint UK_UP_MUTEX__MUTEX_NAME unique (MUTEX_NAME))
create table UP_PAGS_GROUP (PAGS_GROUP_ID number(19,0) not null, DESCRIPTION varchar2(500 char), ENTITY_VERSION number(19,0) not null, NAME varchar2(500 char) not null, primary key (PAGS_GROUP_ID), constraint UK_UP_PAGS_GROUP__NAME unique (NAME))
create table UP_PAGS_GROUP_MEMBERS (PAGS_GROUP_ID number(19,0) not null, PAGS_GROUP_MEMBER_ID number(19,0) not null, primary key (PAGS_GROUP_ID, PAGS_GROUP_MEMBER_ID))
create table UP_PAGS_TEST (PAGS_TEST_ID number(19,0) not null, ATTRIBUTE_NAME varchar2(500 char), ENTITY_VERSION number(19,0) not null, TEST_VALUE varchar2(500 char), TESTER_CLASS varchar2(500 char), PAGS_TEST_GROUP_ID number(19,0) not null, primary key (PAGS_TEST_ID))
create table UP_PAGS_TEST_GROUP (PAGS_TEST_GROUP_ID number(19,0) not null, ENTITY_VERSION number(19,0) not null, PAGS_GROUP_ID number(19,0) not null, primary key (PAGS_TEST_GROUP_ID))
create table UP_PERMISSION_ACTIVITY (ACTIVITY_ID number(19,0) not null, ACTIVITY_DESCRIPTION varchar2(255 char), ENTITY_VERSION number(19,0) not null, ACTIVITY_FNAME varchar2(128 char) not null, ACTIVITY_NAME varchar2(128 char) not null, OWNER_TARGET_PROVIDER varchar2(255 char) not null, OWNER_ID number(19,0), primary key (ACTIVITY_ID), constraint UK_UP_PERMISSION_ACTIVITY__ACTIVITY_FNAME unique (ACTIVITY_FNAME), constraint UK_UP_PERMISSION_ACTIVITY__ACTIVITY_NAME unique (ACTIVITY_NAME))
create table UP_PERMISSION_OWNER (OWNER_ID number(19,0) not null, OWNER_DESCRIPTION varchar2(255 char), ENTITY_VERSION number(19,0) not null, OWNER_FNAME varchar2(128 char) not null, OWNER_NAME varchar2(128 char) not null, primary key (OWNER_ID), constraint UK_UP_PERMISSION_OWNER__OWNER_FNAME unique (OWNER_FNAME))
create table UP_PERSON_ATTR (id number(10,0) not null, ENTITY_VERSION number(19,0) not null, ATTR_NAME varchar2(255 char) not null, USER_DIR_ID number(19,0) not null, primary key (id))
create table UP_PERSON_ATTR_VALUES (ATTR_ID number(10,0) not null, ATTR_VALUE varchar2(255 char), VALUE_ORDER number(10,0) not null, primary key (ATTR_ID, VALUE_ORDER))
create table UP_PERSON_DIR (USER_DIR_ID number(19,0) not null, ENTITY_VERSION number(19,0) not null, LST_PSWD_CGH_DT timestamp(6), USER_NAME varchar2(100 char) not null, ENCRPTD_PSWD varchar2(256 char), primary key (USER_DIR_ID), constraint UK_UP_PERSON_DIR__USER_NAME unique (USER_NAME))
create table UP_PORTAL_COOKIES (PORTAL_COOKIE_ID number(19,0) not null, CREATED timestamp(6) not null, ENTITY_VERSION number(19,0) not null, EXPIRES timestamp(6) not null, COOKIE_VALUE varchar2(100 char) not null, primary key (PORTAL_COOKIE_ID), constraint UK_UP_PORTAL_COOKIES__COOKIE_VALUE unique (COOKIE_VALUE))
create table UP_PORTLET_COOKIES (PORTLET_COOKIE_ID number(19,0) not null, COOKIE_COMMENT varchar2(1000 char), COOKIE_DOMAIN varchar2(500 char), ENTITY_VERSION number(19,0) not null, EXPIRES timestamp(6) not null, COOKIE_NAME varchar2(500 char) not null, COOKIE_PATH varchar2(1000 char), SECURE boolean not null, COOKIE_VALUE varchar2(1000 char) not null, VERSION number(10,0) not null, portalCookie_PORTAL_COOKIE_ID number(19,0), PORTAL_COOKIE_ID number(19,0), primary key (PORTLET_COOKIE_ID), constraint UK_UP_PORTLET_COOKIES__COOKIE_NAME_PORTAL_COOKIE_ID unique (PORTAL_COOKIE_ID, COOKIE_NAME))
create table UP_PORTLET_DEF (PORTLET_DEF_ID number(19,0) not null, ACTION_TIMEOUT number(10,0), PORTLET_DESC varchar2(255 char), ENTITY_VERSION number(19,0) not null, EVENT_TIMEOUT number(10,0), PORTLET_FNAME varchar2(255 char) not null, PORTLET_NAME varchar2(128 char) not null, PORTLET_FRAMEWORK boolean not null, PORTLET_APPLICATION_NAME varchar2(255 char) not null, PORTLET_WEBAPP_NAME varchar2(255 char), AVG_RATING binary_double, RENDER_TIMEOUT number(10,0), RESOURCE_TIMEOUT number(10,0), PORTLET_TIMEOUT number(10,0) not null, PORTLET_TITLE varchar2(128 char) not null, AVG_RATING_USER_COUNT number(19,0), PORTLET_PREFS_ID number(19,0) not null, PORTLET_TYPE_ID number(10,0) not null, primary key (PORTLET_DEF_ID), constraint UK_UP_PORTLET_DEF__PORTLET_FNAME unique (PORTLET_FNAME), constraint UK_UP_PORTLET_DEF__PORTLET_NAME unique (PORTLET_NAME), constraint UK_UP_PORTLET_DEF__PORTLET_PREFS_ID unique (PORTLET_PREFS_ID))
create table UP_PORTLET_DEF_MDATA (PORTLET_ID number(19,0) not null, PORTLET_DESC varchar2(255 char), PORTLET_NAME varchar2(128 char), PORTLET_TITLE varchar2(128 char), LOCALE varchar2(64 char) not null, primary key (PORTLET_ID, LOCALE))
create table UP_PORTLET_DEF_PARAM (PARAM_ID number(19,0) not null, PARAM_DESC varchar2(255 char), PARAM_NAME varchar2(255 char) not null, PARAM_VAL varchar2(2000 char), PORTLET_DEF_ID number(19,0) not null, primary key (PARAM_ID))
create table UP_PORTLET_ENT (PORTLET_ENT_ID number(19,0) not null, ENTITY_VERSION number(19,0) not null, LAYOUT_NODE_ID varchar2(255 char) not null, USER_ID number(10,0) not null, PORTLET_DEF_ID number(19,0) not null, PORTLET_PREFS_ID number(19,0) not null, primary key (PORTLET_ENT_ID), constraint UK_UP_PORTLET_ENT__LAYOUT_NODE_ID_USER_ID unique (LAYOUT_NODE_ID, USER_ID), constraint UK_UP_PORTLET_ENT__PORTLET_PREFS_ID unique (PORTLET_PREFS_ID))
create table UP_PORTLET_ENT__STATES (PORTLET_ENT_ID number(19,0) not null, WINDOW_STATE varchar2(255 char), STYLESHEET_DESCRIPTOR_ID number(19,0) not null, primary key (PORTLET_ENT_ID, STYLESHEET_DESCRIPTOR_ID))
create table UP_PORTLET_LIFECYCLE (ENTRY_ID number(19,0) not null, ENTRY_DATE timestamp(6), LIFECYCLE_STATE_ID number(10,0), USER_ID number(10,0), PORTLET_DEF_ID number(19,0) not null, primary key (ENTRY_ID))
create table UP_PORTLET_LIST (ID varchar2(255 char) not null, CREATED_BY varchar2(255 char) not null, CREATED_ON timestamp(6) not null, NAME varchar2(255 char) not null, OWNER_USERNAME varchar2(255 char) not null, UPDATED_BY varchar2(255 char) not null, UPDATED_ON timestamp(6) not null, primary key (ID), constraint UK_UP_PORTLET_LIST__NAME_OWNER_USERNAME unique (OWNER_USERNAME, NAME))
create table UP_PORTLET_LIST_ITEM (ID varchar2(255 char) not null, ENTITY_ID varchar2(255 char) not null, LIST_ORDER number(10,0) not null, LIST_ID varchar2(255 char) not null, primary key (ID), constraint UK_UP_PORTLET_LIST_ITEM__ENTITY_ID_LIST_ID_LIST_ORDER unique (LIST_ID, LIST_ORDER, ENTITY_ID), constraint UK_UP_PORTLET_LIST_ITEM__ENTITY_ID_LIST_ID unique (LIST_ID, ENTITY_ID))
create table UP_PORTLET_PREF (PORTLET_PREF_ID number(19,0) not null, ENTITY_VERSION number(19,0) not null, PREF_NAME clob, NULL_VALUES boolean not null, READ_ONLY boolean not null, PORTLET_PREFS_ID number(19,0), PREF_ORDER number(10,0), primary key (PORTLET_PREF_ID))
create table UP_PORTLET_PREFS (PORTLET_PREFS_ID number(19,0) not null, ENTITY_VERSION number(19,0) not null, primary key (PORTLET_PREFS_ID))
create table UP_PORTLET_PREF_VALUES (PORTLET_PREF_ID number(19,0) not null, PREF_VALUE clob, VALUE_ORDER number(10,0) not null, primary key (PORTLET_PREF_ID, VALUE_ORDER))
create table UP_PORTLET_RATING (USER_NAME varchar2(255 char) not null, RATING number(10,0), REVIEW varchar2(160 char), PORTLET_ID number(19,0) not null, primary key (PORTLET_ID, USER_NAME))
create table UP_PORTLET_TYPE (TYPE_ID number(10,0) not null, TYPE_DEF_URI varchar2(255 char) not null, TYPE_DESCR varchar2(2000 char), ENTITY_VERSION number(19,0) not null, TYPE_NAME varchar2(70 char), primary key (TYPE_ID), constraint UK_UP_PORTLET_TYPE__TYPE_NAME unique (TYPE_NAME))
create table UP_PROFILE_SELECTION (SELECTION_ID number(10,0) not null, ENTITY_VERSION number(19,0) not null, PROFILE_FNAME varchar2(70 char) not null, USERNAME varchar2(70 char) not null, primary key (SELECTION_ID), constraint UK_UP_PROFILE_SELECTION__USERNAME unique (USERNAME))
create table UP_SS_DESC (SS_DESC_ID number(19,0) not null, DESCRIPTION varchar2(2000 char), ENTITY_VERSION number(19,0) not null, SS_NAME varchar2(100 char) not null, STYLESHEET varchar2(2000 char) not null, URL_SYNTAX_HELPER_NAME varchar2(100 char), primary key (SS_DESC_ID), constraint UK_UP_SS_DESC__SS_NAME unique (SS_NAME))
create table UP_SS_DESC_LAY_ATTR (SS_DESC_LAYOUT_ATTR_ID number(19,0) not null, DEFAULT_VALUE varchar2(500 char), DESCRIPTION varchar2(2000 char), DATA_NAME varchar2(100 char) not null, PERSISTENCE_SCOPE varchar2(255 char) not null, ENTITY_VERSION number(19,0) not null, SS_DESC_ID number(19,0) not null, primary key (SS_DESC_LAYOUT_ATTR_ID))
create table UP_SS_DESC_LAY_ATTR_ELMS (ATTR_ID number(19,0) not null, ELEMENT_NAME varchar2(255 char), constraint UK_UP_SS_DESC_LAY_ATTR_ELMS__ATTR_ID_ELEMENT_NAME unique (ATTR_ID, ELEMENT_NAME))
create table UP_SS_DESC_OUTPUT_PROP (SS_DESC_LAYOUT_ATTR_ID number(19,0) not null, DEFAULT_VALUE varchar2(500 char), DESCRIPTION varchar2(2000 char), DATA_NAME varchar2(100 char) not null, PERSISTENCE_SCOPE varchar2(255 char) not null, ENTITY_VERSION number(19,0) not null, SS_DESC_ID number(19,0) not null, primary key (SS_DESC_LAYOUT_ATTR_ID))
create table UP_SS_DESC_PARAM (SS_DESC_PARAM_ID number(19,0) not null, DEFAULT_VALUE varchar2(500 char), DESCRIPTION varchar2(2000 char), DATA_NAME varchar2(100 char) not null, PERSISTENCE_SCOPE varchar2(255 char) not null, ENTITY_VERSION number(19,0) not null, SS_DESC_ID number(19,0) not null, primary key (SS_DESC_PARAM_ID))
create table UP_SS_USER_PREF (SS_USER_PREF_ID number(19,0) not null, ENTITY_VERSION number(19,0) not null, PROFILE_ID number(10,0) not null, USER_ID number(10,0) not null, UP_SS_DESCRIPTOR_ID number(19,0) not null, primary key (SS_USER_PREF_ID), constraint UK_UP_SS_USER_PREF__PROFILE_ID_UP_SS_DESCRIPTOR_ID_USER_ID unique (PROFILE_ID, UP_SS_DESCRIPTOR_ID, USER_ID))
create table UP_SS_USER_PREF_LAY_ATTR (UP_SS_USER_PREF_LAY_ATTR_ID number(19,0) not null, ENTITY_VERSION number(19,0) not null, NODE_ID varchar2(200 char) not null, SS_USER_PREF_ID number(19,0) not null, primary key (UP_SS_USER_PREF_LAY_ATTR_ID))
create table UP_SS_USER_PREF_LAY_ATTR_VAL (UP_SS_USER_PREF_LAY_ATTR_ID number(19,0) not null, ATTR_VALUE varchar2(2000 char) not null, ATTR_NAME varchar2(500 char) not null, primary key (UP_SS_USER_PREF_LAY_ATTR_ID, ATTR_NAME))
create table UP_SS_USER_PREF_OUTPUT_PROP (SS_USER_PREF_ID number(19,0) not null, PROP_VALUE varchar2(2000 char) not null, PROP_NAME varchar2(500 char) not null, primary key (SS_USER_PREF_ID, PROP_NAME))
create table UP_SS_USER_PREF_PARAM (SS_USER_PREF_ID number(19,0) not null, PARAM_VALUE varchar2(2000 char) not null, PARAM_NAME varchar2(500 char) not null, primary key (SS_USER_PREF_ID, PARAM_NAME))
create table UP_TENANT (TENANT_ID number(19,0) not null, TENANT_FNAME varchar2(128 char) not null, TENANT_NAME varchar2(255 char) not null, primary key (TENANT_ID), constraint UK_UP_TENANT__TENANT_FNAME unique (TENANT_FNAME), constraint UK_UP_TENANT__TENANT_NAME unique (TENANT_NAME))
create table UP_TENANT_ATTRIBUTES (TENANT_ID number(19,0) not null, ATTR_VALUE varchar2(2000 char) not null, ATTR_NAME varchar2(500 char) not null, primary key (TENANT_ID, ATTR_NAME))
create table UP_VERSION (VERSION_ID number(19,0) not null, ENTITY_VERSION number(19,0) not null, LOCAL_VER number(10,0), MAJOR_VER number(10,0) not null, MINOR_VER number(10,0) not null, PATCH_VER number(10,0) not null, PRODUCT varchar2(128 char) not null, primary key (VERSION_ID), constraint UK_UP_VERSION__PRODUCT unique (PRODUCT))
-- PortalDb drop
drop sequence if exists UP_DLM_EVALUATOR_SEQ
drop sequence if exists UP_MESSAGE_SEQ
drop sequence if exists UP_MUTEX_SEQ
drop sequence if exists UP_PAGS_GROUP_SEQ
drop sequence if exists UP_PAGS_TEST_GROUP_SEQ
drop sequence if exists UP_PAGS_TEST_SEQ
drop sequence if exists UP_PERMISSION_ACTIVITY_SEQ
drop sequence if exists UP_PERMISSION_OWNER_SEQ
drop sequence if exists UP_PERSON_ATTR_SEQ
drop sequence if exists UP_PERSON_DIR_SEQ
drop sequence if exists UP_PORTAL_COOKIES_SEQ
drop sequence if exists UP_PORTLET_COOKIES_SEQ
drop sequence if exists UP_PORTLET_DEF_PARAM_SEQ
drop sequence if exists UP_PORTLET_DEF_SEQ
drop sequence if exists UP_PORTLET_ENT_SEQ
drop sequence if exists UP_PORTLET_LIFECYCLE_SEQ
drop sequence if exists UP_PORTLET_PREFS_SEQ
drop sequence if exists UP_PORTLET_PREF_SEQ
drop sequence if exists UP_PORTLET_TYPE_SEQ
drop sequence if exists UP_PROFILE_SELECTION_SEQ
drop sequence if exists UP_SS_DESC_LAY_ATTR_SEQ
drop sequence if exists UP_SS_DESC_OUTPUT_PROP_SEQ
drop sequence if exists UP_SS_DESC_PARAM_SEQ
drop sequence if exists UP_SS_DESC_SEQ
drop sequence if exists UP_SS_USER_PREF_LAY_ATTR_SEQ
drop sequence if exists UP_SS_USER_PREF_SEQ
drop sequence if exists UP_TENANT_SEQ
drop sequence if exists UP_VERSION_SEQ
drop table if exists UP_DLM_EVALUATOR cascade constraints
drop table if exists UP_DLM_EVALUATOR_PAREN cascade constraints
drop table if exists UP_JGROUPS_AUTH cascade constraints
drop table if exists UP_MESSAGE cascade constraints
drop table if exists UP_MUTEX cascade constraints
drop table if exists UP_PAGS_GROUP cascade constraints
drop table if exists UP_PAGS_GROUP_MEMBERS cascade constraints
drop table if exists UP_PAGS_TEST cascade constraints
drop table if exists UP_PAGS_TEST_GROUP cascade constraints
drop table if exists UP_PERMISSION_ACTIVITY cascade constraints
drop table if exists UP_PERMISSION_OWNER cascade constraints
drop table if exists UP_PERSON_ATTR cascade constraints
drop table if exists UP_PERSON_ATTR_VALUES cascade constraints
drop table if exists UP_PERSON_DIR cascade constraints
drop table if exists UP_PORTAL_COOKIES cascade constraints
drop table if exists UP_PORTLET_COOKIES cascade constraints
drop table if exists UP_PORTLET_DEF cascade constraints
drop table if exists UP_PORTLET_DEF_MDATA cascade constraints
drop table if exists UP_PORTLET_DEF_PARAM cascade constraints
drop table if exists UP_PORTLET_ENT cascade constraints
drop table if exists UP_PORTLET_ENT__STATES cascade constraints
drop table if exists UP_PORTLET_LIFECYCLE cascade constraints
drop table if exists UP_PORTLET_LIST cascade constraints
drop table if exists UP_PORTLET_LIST_ITEM cascade constraints
drop table if exists UP_PORTLET_PREF cascade constraints
drop table if exists UP_PORTLET_PREFS cascade constraints
drop table if exists UP_PORTLET_PREF_VALUES cascade constraints
drop table if exists UP_PORTLET_RATING cascade constraints
drop table if exists UP_PORTLET_TYPE cascade constraints
drop table if exists UP_PROFILE_SELECTION cascade constraints
drop table if exists UP_SS_DESC cascade constraints
drop table if exists UP_SS_DESC_LAY_ATTR cascade constraints
drop table if exists UP_SS_DESC_LAY_ATTR_ELMS cascade constraints
drop table if exists UP_SS_DESC_OUTPUT_PROP cascade constraints
drop table if exists UP_SS_DESC_PARAM cascade constraints
drop table if exists UP_SS_USER_PREF cascade constraints
drop table if exists UP_SS_USER_PREF_LAY_ATTR cascade constraints
drop table if exists UP_SS_USER_PREF_LAY_ATTR_VAL cascade constraints
drop table if exists UP_SS_USER_PREF_OUTPUT_PROP cascade constraints
drop table if exists UP_SS_USER_PREF_PARAM cascade constraints
drop table if exists UP_TENANT cascade constraints
drop table if exists UP_TENANT_ATTRIBUTES cascade constraints
drop table if exists UP_VERSION cascade constraints
-- RawEventsDb create
create index IDX_UP_ANALYTICS_EVENTS_SERVER_ID on UP_ANALYTICS_EVENTS (SERVER_ID)
create index IDX_UP_ANALYTICS_EVENTS_SESSION_ID on UP_ANALYTICS_EVENTS (SESSION_ID)
create index IDX_UP_ANALYTICS_EVENTS_TIMESTAMP on UP_ANALYTICS_EVENTS (TIMESTAMP)
create index IDX_UP_ANALYTICS_EVENTS_USER_NAME on UP_ANALYTICS_EVENTS (USER_NAME)
create index IDX_UP_RAW_EVENTS_AGGREGATED on UP_RAW_EVENTS (AGGREGATED)
create index IDX_UP_RAW_EVENTS_ERR_AGGR on UP_RAW_EVENTS (ERROR_AGGR)
create index IDX_UP_RAW_EVENTS_SERVER_ID on UP_RAW_EVENTS (SERVER_ID)
create index IDX_UP_RAW_EVENTS_SESSION_ID on UP_RAW_EVENTS (SESSION_ID)
create index IDX_UP_RAW_EVENTS_TIMESTAMP on UP_RAW_EVENTS (TIMESTAMP)
create index IDX_UP_RAW_EVENTS_USER_NAME on UP_RAW_EVENTS (USER_NAME)
create sequence UP_ANALYTICS_EVENTS_SEQ start with 1 increment by 1000
create sequence UP_RAW_EVENTS_SEQ start with 1 increment by 1000
create table UP_ANALYTICS_EVENTS (EVENT_ID number(19,0) not null, EVENT_DATA clob not null, SESSION_ID varchar2(500 char) not null, EVENT_TYPE varchar2(200 char) not null, SERVER_ID varchar2(200 char) not null, TIMESTAMP timestamp(6) not null, USER_NAME varchar2(100 char) not null, primary key (EVENT_ID))
create table UP_RAW_EVENTS (EVENT_ID number(19,0) not null, AGGREGATED boolean, ERROR_AGGR boolean, EVENT_DATA clob not null, SESSION_ID varchar2(500 char) not null, EVENT_TYPE varchar2(200 char) not null, SERVER_ID varchar2(200 char) not null, TIMESTAMP timestamp(6) not null, USER_NAME varchar2(100 char) not null, primary key (EVENT_ID))
-- RawEventsDb drop
drop sequence if exists UP_ANALYTICS_EVENTS_SEQ
drop sequence if exists UP_RAW_EVENTS_SEQ
drop table if exists UP_ANALYTICS_EVENTS cascade constraints
drop table if exists UP_RAW_EVENTS cascade constraints
-- AggrEventsDb create
alter table if exists UP_CONCURRENT_USER_AGGR add constraint FK_UP_CONCURRENT_USER_AGGR__AGGR_GROUP_ID foreign key (AGGR_GROUP_ID) references UP_AGGR_GROUP_MAPPING
alter table if exists UP_CONCURRENT_USER_AGGR add constraint FK_UP_CONCURRENT_USER_AGGR__DATE_DIMENSION_ID foreign key (DATE_DIMENSION_ID) references UP_DATE_DIMENSION
alter table if exists UP_CONCURRENT_USER_AGGR add constraint FK_UP_CONCURRENT_USER_AGGR__TIME_DIMENSION_ID foreign key (TIME_DIMENSION_ID) references UP_TIME_DIMENSION
alter table if exists UP_CONCURRENT_USER_AGGR add constraint FK_UP_CONCURRENT_USER_AGGR__UNIQUE_STRINGS_ID foreign key (UNIQUE_STRINGS_ID) references UP_UNIQUE_STR
alter table if exists UP_EVENT_AGGR_CONF_GROUPS_EXC add constraint FK_UP_EVENT_AGGR_CONF_GROUPS_EXC__GROUP_ID foreign key (GROUP_ID) references UP_AGGR_GROUP_MAPPING
alter table if exists UP_EVENT_AGGR_CONF_GROUPS_EXC add constraint FK_UP_EVENT_AGGR_CONF_GROUPS_EXC__UP_EVENT_AGGR_CONF_GROUPS_ID foreign key (UP_EVENT_AGGR_CONF_GROUPS_ID) references UP_EVENT_AGGR_CONF_GROUPS
alter table if exists UP_EVENT_AGGR_CONF_GROUPS_INC add constraint FK_UP_EVENT_AGGR_CONF_GROUPS_INC__GROUP_ID foreign key (GROUP_ID) references UP_AGGR_GROUP_MAPPING
alter table if exists UP_EVENT_AGGR_CONF_GROUPS_INC add constraint FK_UP_EVENT_AGGR_CONF_GROUPS_INC__UP_EVENT_AGGR_CONF_GROUPS_ID foreign key (UP_EVENT_AGGR_CONF_GROUPS_ID) references UP_EVENT_AGGR_CONF_GROUPS
alter table if exists UP_EVENT_AGGR_CONF_INTRVL_EXC add constraint FK_UP_EVENT_AGGR_CONF_INTRVL_EXC__UP_EVENT_AGGR_CONF_INTRVL_ID foreign key (UP_EVENT_AGGR_CONF_INTRVL_ID) references UP_EVENT_AGGR_CONF_INTRVL
alter table if exists UP_EVENT_AGGR_CONF_INTRVL_INC add constraint FK_UP_EVENT_AGGR_CONF_INTRVL_INC__UP_EVENT_AGGR_CONF_INTRVL_ID foreign key (UP_EVENT_AGGR_CONF_INTRVL_ID) references UP_EVENT_AGGR_CONF_INTRVL
alter table if exists UP_EVENT_SESSION_GROUPS add constraint FK_UP_EVENT_SESSION_GROUPS__GROUP_ID foreign key (GROUP_ID) references UP_AGGR_GROUP_MAPPING
alter table if exists UP_EVENT_SESSION_GROUPS add constraint FK_UP_EVENT_SESSION_GROUPS__UP_EVENT_SESSION_ID foreign key (UP_EVENT_SESSION_ID) references UP_EVENT_SESSION
alter table if exists UP_LOGIN_EVENT_AGGR add constraint FK_UP_LOGIN_EVENT_AGGR__AGGR_GROUP_ID foreign key (AGGR_GROUP_ID) references UP_AGGR_GROUP_MAPPING
alter table if exists UP_LOGIN_EVENT_AGGR add constraint FK_UP_LOGIN_EVENT_AGGR__DATE_DIMENSION_ID foreign key (DATE_DIMENSION_ID) references UP_DATE_DIMENSION
alter table if exists UP_LOGIN_EVENT_AGGR add constraint FK_UP_LOGIN_EVENT_AGGR__TIME_DIMENSION_ID foreign key (TIME_DIMENSION_ID) references UP_TIME_DIMENSION
alter table if exists UP_LOGIN_EVENT_AGGR add constraint FK_UP_LOGIN_EVENT_AGGR__UNIQUE_STRINGS_ID foreign key (UNIQUE_STRINGS_ID) references UP_UNIQUE_STR
alter table if exists UP_PORTLET_EXEC_AGGR add constraint FK_UP_PORTLET_EXEC_AGGR__AGGR_GROUP_ID foreign key (AGGR_GROUP_ID) references UP_AGGR_GROUP_MAPPING
alter table if exists UP_PORTLET_EXEC_AGGR add constraint FK_UP_PORTLET_EXEC_AGGR__AGGR_PORTLET_ID foreign key (AGGR_PORTLET_ID) references UP_AGGR_PORTLET_MAPPING
alter table if exists UP_PORTLET_EXEC_AGGR add constraint FK_UP_PORTLET_EXEC_AGGR__DATE_DIMENSION_ID foreign key (DATE_DIMENSION_ID) references UP_DATE_DIMENSION
alter table if exists UP_PORTLET_EXEC_AGGR add constraint FK_UP_PORTLET_EXEC_AGGR__TIME_DIMENSION_ID foreign key (TIME_DIMENSION_ID) references UP_TIME_DIMENSION
alter table if exists UP_PORTLET_LAYOUT_AGGR add constraint FK_UP_PORTLET_LAYOUT_AGGR__AGGR_GROUP_ID foreign key (AGGR_GROUP_ID) references UP_AGGR_GROUP_MAPPING
alter table if exists UP_PORTLET_LAYOUT_AGGR add constraint FK_UP_PORTLET_LAYOUT_AGGR__AGGR_PORTLET_ID foreign key (AGGR_PORTLET_ID) references UP_AGGR_PORTLET_MAPPING
alter table if exists UP_PORTLET_LAYOUT_AGGR add constraint FK_UP_PORTLET_LAYOUT_AGGR__DATE_DIMENSION_ID foreign key (DATE_DIMENSION_ID) references UP_DATE_DIMENSION
alter table if exists UP_PORTLET_LAYOUT_AGGR add constraint FK_UP_PORTLET_LAYOUT_AGGR__TIME_DIMENSION_ID foreign key (TIME_DIMENSION_ID) references UP_TIME_DIMENSION
alter table if exists UP_SEARCH_REQ_AGGR add constraint FK_UP_SEARCH_REQ_AGGR__AGGR_GROUP_ID foreign key (AGGR_GROUP_ID) references UP_AGGR_GROUP_MAPPING
alter table if exists UP_SEARCH_REQ_AGGR add constraint FK_UP_SEARCH_REQ_AGGR__DATE_DIMENSION_ID foreign key (DATE_DIMENSION_ID) references UP_DATE_DIMENSION
alter table if exists UP_SEARCH_REQ_AGGR add constraint FK_UP_SEARCH_REQ_AGGR__TIME_DIMENSION_ID foreign key (TIME_DIMENSION_ID) references UP_TIME_DIMENSION
alter table if exists UP_TAB_RENDER_AGGR add constraint FK_UP_TAB_RENDER_AGGR__AGGR_GROUP_ID foreign key (AGGR_GROUP_ID) references UP_AGGR_GROUP_MAPPING
alter table if exists UP_TAB_RENDER_AGGR add constraint FK_UP_TAB_RENDER_AGGR__AGGR_TAB_ID foreign key (AGGR_TAB_ID) references UP_AGGR_TAB_MAPPING
alter table if exists UP_TAB_RENDER_AGGR add constraint FK_UP_TAB_RENDER_AGGR__DATE_DIMENSION_ID foreign key (DATE_DIMENSION_ID) references UP_DATE_DIMENSION
alter table if exists UP_TAB_RENDER_AGGR add constraint FK_UP_TAB_RENDER_AGGR__TIME_DIMENSION_ID foreign key (TIME_DIMENSION_ID) references UP_TIME_DIMENSION
alter table if exists UP_UNIQUE_STR_SEGMENT add constraint FK_UP_UNIQUE_STR_SEGMENT__UNIQUE_STR_ID foreign key (UNIQUE_STR_ID) references UP_UNIQUE_STR
alter table if exists UP_UNIQUE_STR_SEGMENT__UIDS add constraint FK_UP_UNIQUE_STR_SEGMENT__UIDS__UNIQUE_STR_SEGMENT_ID foreign key (UNIQUE_STR_SEGMENT_ID) references UP_UNIQUE_STR_SEGMENT
create index IDX_UP_CONC_USER_AGGR_DTI on UP_CONCURRENT_USER_AGGR (DATE_DIMENSION_ID, TIME_DIMENSION_ID, AGGR_INTERVAL)
create index IDX_UP_CONC_USER_GRP on UP_CONCURRENT_USER_AGGR (AGGR_GROUP_ID)
create index IDX_UP_CONC_USER_INTRVL on UP_CONCURRENT_USER_AGGR (AGGR_INTERVAL)
create index IDX_UP_DD_DAY on UP_DATE_DIMENSION (DD_DAY)
create index IDX_UP_DD_MONTH on UP_DATE_DIMENSION (DD_MONTH)
create index IDX_UP_DD_QUARTER on UP_DATE_DIMENSION (DD_QUARTER)
create index IDX_UP_DD_TERM on UP_DATE_DIMENSION (DD_TERM)
create index IDX_UP_DD_WEEK on UP_DATE_DIMENSION (DD_WEEK)
create index IDX_UP_DD_YEAR on UP_DATE_DIMENSION (DD_YEAR)
create index IDX_UP_EVENT_SESSION_DATE on UP_EVENT_SESSION (LAST_ACCESSED)
create index IDX_UP_LOGIN_EVENT_AGGR_DTI on UP_LOGIN_EVENT_AGGR (DATE_DIMENSION_ID, TIME_DIMENSION_ID, AGGR_INTERVAL)
create index IDX_UP_LOGIN_EVENT_GRP on UP_LOGIN_EVENT_AGGR (AGGR_GROUP_ID)
create index IDX_UP_LOGIN_EVENT_INTRVL on UP_LOGIN_EVENT_AGGR (AGGR_INTERVAL)
create index IDX_UP_PLT_EXEC_AGGR_DTI on UP_PORTLET_EXEC_AGGR (DATE_DIMENSION_ID, TIME_DIMENSION_ID, AGGR_INTERVAL)
create index IDX_UP_PLT_EXEC_AGGR_DTIC on UP_PORTLET_EXEC_AGGR (DATE_DIMENSION_ID, TIME_DIMENSION_ID, AGGR_INTERVAL, STATS_COMPLETE)
create index IDX_UP_PLT_EXEC_GRP on UP_PORTLET_EXEC_AGGR (AGGR_GROUP_ID)
create index IDX_UP_PLT_EXEC_INTRVL on UP_PORTLET_EXEC_AGGR (AGGR_INTERVAL)
create index IDX_UP_PORTLET_LAYOUT_AGGR_DTI on UP_PORTLET_LAYOUT_AGGR (DATE_DIMENSION_ID, TIME_DIMENSION_ID, AGGR_INTERVAL)
create index IDX_UP_PORTLET_LAYOUT_GRP on UP_PORTLET_LAYOUT_AGGR (AGGR_GROUP_ID)
create index IDX_UP_PORTLET_LAYOUT_INTRVL on UP_PORTLET_LAYOUT_AGGR (AGGR_INTERVAL)
create index IDX_UP_SEARCH_REQ_AGGR_DTI on UP_SEARCH_REQ_AGGR (DATE_DIMENSION_ID, TIME_DIMENSION_ID, AGGR_INTERVAL)
create index IDX_UP_SEARCH_REQ_GRP on UP_SEARCH_REQ_AGGR (AGGR_GROUP_ID)
create index IDX_UP_SEARCH_REQ_INTRVL on UP_SEARCH_REQ_AGGR (AGGR_INTERVAL)
create index IDX_UP_SEARCH_REQ_TRM on UP_SEARCH_REQ_AGGR (SEARCH_TERM)
create index IDX_UP_TAB_REND_AGGR_DTI on UP_TAB_RENDER_AGGR (DATE_DIMENSION_ID, TIME_DIMENSION_ID, AGGR_INTERVAL)
create index IDX_UP_TAB_REND_AGGR_DTIC on UP_TAB_RENDER_AGGR (DATE_DIMENSION_ID, TIME_DIMENSION_ID, AGGR_INTERVAL, STATS_COMPLETE)
create index IDX_UP_TAB_REND_GRP on UP_TAB_RENDER_AGGR (AGGR_GROUP_ID)
create index IDX_UP_TAB_REND_INTRVL on UP_TAB_RENDER_AGGR (AGGR_INTERVAL)
create index IDX_UP_TD_FIVE_MIN_INCR on UP_TIME_DIMENSION (TD_FIVE_MINUTE_INCREMENT)
create index IDX_UP_TD_HOUR on UP_TIME_DIMENSION (TD_HOUR)
create index IDX_UP_TD_MINUTE on UP_TIME_DIMENSION (TD_MINUTE)
create sequence UP_ACADEMIC_TERM_DETAIL_SEQ start with 1 increment by 1
create sequence UP_AGGR_GROUP_MAPPING_SEQ start with 1 increment by 10
create sequence UP_AGGR_PORTLET_MAPPING_SEQ start with 1 increment by 10
create sequence UP_AGGR_TAB_MAPPING_SEQ start with 1 increment by 10
create sequence UP_CONCURRENT_USER_AGGR_SEQ start with 1 increment by 1000
create sequence UP_DATE_DIMENSION_SEQ start with 1 increment by 1
create sequence UP_EVENT_AGGR_CONF_GROUPS_SEQ start with 1 increment by 1
create sequence UP_EVENT_AGGR_CONF_INTRVL_SEQ start with 1 increment by 1
create sequence UP_EVENT_AGGR_STATUS_SEQ start with 1 increment by 10
create sequence UP_EVENT_SESSION_SEQ start with 1 increment by 100
create sequence UP_LOGIN_EVENT_AGGR_SEQ start with 1 increment by 1000
create sequence UP_PORTLET_EXEC_AGGR_SEQ start with 1 increment by 10000
create sequence UP_PORTLET_LAYOUT_AGGR_SEQ start with 1 increment by 1000
create sequence UP_QUARTER_DETAIL_SEQ start with 1 increment by 1
create sequence UP_SEARCH_REQ_AGGR_SEQ start with 1 increment by 1000
create sequence UP_TAB_RENDER_AGGR_SEQ start with 1 increment by 5000
create sequence UP_TIME_DIMENSION_SEQ start with 1 increment by 1
create sequence UP_UNIQUE_STR_SEGMENT_SEQ start with 1 increment by 1000
create sequence UP_UNIQUE_STR_SEQ start with 1 increment by 1000
create table UP_ACADEMIC_TERM_DETAIL (TERM_ID number(19,0) not null, TERM_END timestamp(6) not null, TERM_START timestamp(6) not null, TERM_NAME varchar2(255 char) not null, primary key (TERM_ID), constraint UK_UP_ACADEMIC_TERM_DETAIL__TERM_END_TERM_START unique (TERM_END, TERM_START))
create table UP_AGGR_GROUP_MAPPING (ID number(19,0) not null, GROUP_NAME varchar2(200 char) not null, GROUP_SERVICE varchar2(200 char) not null, primary key (ID), constraint UK_UP_AGGR_GROUP_MAPPING__GROUP_NAME_GROUP_SERVICE unique (GROUP_NAME, GROUP_SERVICE))
create table UP_AGGR_PORTLET_MAPPING (ID number(19,0) not null, PORTLET_FNAME varchar2(255 char) not null, PORTLET_NAME varchar2(128 char) not null, primary key (ID), constraint UK_UP_AGGR_PORTLET_MAPPING__PORTLET_FNAME unique (PORTLET_FNAME))
create table UP_AGGR_TAB_MAPPING (ID number(19,0) not null, FRAGMENT_NAME varchar2(200 char) not null, TAB_NAME varchar2(200 char) not null, primary key (ID), constraint UK_UP_AGGR_TAB_MAPPING__FRAGMENT_NAME_TAB_NAME unique (FRAGMENT_NAME, TAB_NAME))
create table UP_CONCURRENT_USER_AGGR (ID number(19,0) not null, DURATION number(10,0) not null, AGGR_INTERVAL varchar2(255 char) not null, CONCURRENT_USERS number(10,0) not null, AGGR_GROUP_ID number(19,0) not null, DATE_DIMENSION_ID number(19,0) not null, TIME_DIMENSION_ID number(19,0) not null, UNIQUE_STRINGS_ID number(19,0), primary key (ID), constraint UK_UP_CONCURRENT_USER_AGGR__AGGR_GROUP_ID_AGGR_INTERVA_6d51c5a1 unique (AGGR_GROUP_ID, DATE_DIMENSION_ID, AGGR_INTERVAL, TIME_DIMENSION_ID), constraint UK_UP_CONCURRENT_USER_AGGR__UNIQUE_STRINGS_ID unique (UNIQUE_STRINGS_ID))
create table UP_DATE_DIMENSION (DATE_ID number(19,0) not null, DD_DATE date not null, DD_DAY number(10,0) not null, DD_MONTH number(10,0) not null, DD_QUARTER number(10,0) not null, DD_TERM varchar2(200 char), DD_WEEK number(10,0) not null, DD_YEAR number(10,0) not null, primary key (DATE_ID), constraint UK_UP_DATE_DIMENSION__DD_DATE unique (DD_DATE))
create table UP_EVENT_AGGR_CONF_GROUPS (ID number(19,0) not null, AGGREGATOR_TYPE varchar2(255 char) not null, ENTITY_VERSION number(19,0) not null, primary key (ID), constraint UK_UP_EVENT_AGGR_CONF_GROUPS__AGGREGATOR_TYPE unique (AGGREGATOR_TYPE))
create table UP_EVENT_AGGR_CONF_GROUPS_EXC (UP_EVENT_AGGR_CONF_GROUPS_ID number(19,0) not null, GROUP_ID number(19,0) not null, primary key (UP_EVENT_AGGR_CONF_GROUPS_ID, GROUP_ID))
create table UP_EVENT_AGGR_CONF_GROUPS_INC (UP_EVENT_AGGR_CONF_GROUPS_ID number(19,0) not null, GROUP_ID number(19,0) not null, primary key (UP_EVENT_AGGR_CONF_GROUPS_ID, GROUP_ID))
create table UP_EVENT_AGGR_CONF_INTRVL (ID number(19,0) not null, AGGREGATOR_TYPE varchar2(255 char) not null, ENTITY_VERSION number(19,0) not null, primary key (ID), constraint UK_UP_EVENT_AGGR_CONF_INTRVL__AGGREGATOR_TYPE unique (AGGREGATOR_TYPE))
create table UP_EVENT_AGGR_CONF_INTRVL_EXC (UP_EVENT_AGGR_CONF_INTRVL_ID number(19,0) not null, AGGR_INTERVAL varchar2(255 char) not null, primary key (UP_EVENT_AGGR_CONF_INTRVL_ID, AGGR_INTERVAL))
create table UP_EVENT_AGGR_CONF_INTRVL_INC (UP_EVENT_AGGR_CONF_INTRVL_ID number(19,0) not null, AGGR_INTERVAL varchar2(255 char) not null, primary key (UP_EVENT_AGGR_CONF_INTRVL_ID, AGGR_INTERVAL))
create table UP_EVENT_AGGR_STATUS (ID number(19,0) not null, ENTITY_VERSION number(19,0) not null, LAST_END timestamp(6), LAST_EVENT_DATE timestamp(6), LAST_START timestamp(6), PROCESSING_TYPE varchar2(255 char) not null, SERVER_NAME varchar2(200 char), primary key (ID), constraint UK_UP_EVENT_AGGR_STATUS__PROCESSING_TYPE unique (PROCESSING_TYPE))
create table UP_EVENT_SESSION (ID number(19,0) not null, SESSION_ID varchar2(500 char) not null, LAST_ACCESSED timestamp(6) not null, primary key (ID), constraint UK_UP_EVENT_SESSION__SESSION_ID unique (SESSION_ID))
create table UP_EVENT_SESSION_GROUPS (UP_EVENT_SESSION_ID number(19,0) not null, GROUP_ID number(19,0) not null, primary key (UP_EVENT_SESSION_ID, GROUP_ID))
create table UP_LOGIN_EVENT_AGGR (ID number(19,0) not null, DURATION number(10,0) not null, AGGR_INTERVAL varchar2(255 char) not null, LOGIN_COUNT number(10,0) not null, UNIQUE_LOGIN_COUNT number(10,0) not null, AGGR_GROUP_ID number(19,0) not null, DATE_DIMENSION_ID number(19,0) not null, TIME_DIMENSION_ID number(19,0) not null, UNIQUE_STRINGS_ID number(19,0), primary key (ID), constraint UK_UP_LOGIN_EVENT_AGGR__AGGR_GROUP_ID_AGGR_INTERVAL_DA_ed91d300 unique (AGGR_GROUP_ID, DATE_DIMENSION_ID, AGGR_INTERVAL, TIME_DIMENSION_ID), constraint UK_UP_LOGIN_EVENT_AGGR__UNIQUE_STRINGS_ID unique (UNIQUE_STRINGS_ID))
create table UP_PORTLET_EXEC_AGGR (ID number(19,0) not null, DURATION number(10,0) not null, AGGR_INTERVAL varchar2(255 char) not null, STATS_COMPLETE boolean not null, TIME_COUNT number(10,0) not null, GEOMETRIC_MEAN_TIME binary_double not null, MAX_TIME binary_double not null, MEAN_TIME binary_double not null, MIN_TIME binary_double not null, POPULATION_VARIANCE_TIME binary_double not null, SECOND_MOMENT_TIME binary_double not null, STD_DEVIATION_TIME binary_double not null, CM_MAX_N number(19,0), CM_MAX_VALUE binary_double, CM_MIN_N number(19,0), CM_MIN_VALUE binary_double, CM_2MMNT_M2 binary_double, CM_1MMNT_DEV binary_double, CM_1MMNT_M1 binary_double, CM_1MMNT_N number(19,0), CM_1MMNT_NDEV binary_double, CM_SUM_N number(19,0), CM_SUM_VALUE binary_double, CM_SUMOLOGS_N number(10,0), CM_SUMOLOGS_VALUE binary_double, CM_SUMOSQRS_N number(19,0), CM_SUMOSQRS_VALUE binary_double, SUM_TIME binary_double not null, SUM_OF_LOGS_TIME binary_double not null, SUMSQ_TIME binary_double not null, VARIANCE_TIME binary_double not null, EXECUTION_TYPE varchar2(50 char) not null, AGGR_GROUP_ID number(19,0) not null, DATE_DIMENSION_ID number(19,0) not null, TIME_DIMENSION_ID number(19,0) not null, AGGR_PORTLET_ID number(19,0) not null, primary key (ID), constraint UK_UP_PORTLET_EXEC_AGGR__AGGR_GROUP_ID_AGGR_INTERVAL_A_c2860ef4 unique (AGGR_GROUP_ID, DATE_DIMENSION_ID, AGGR_INTERVAL, TIME_DIMENSION_ID, AGGR_PORTLET_ID, EXECUTION_TYPE))
create table UP_PORTLET_LAYOUT_AGGR (ID number(19,0) not null, DURATION number(10,0) not null, AGGR_INTERVAL varchar2(255 char) not null, ADD_COUNT number(10,0) not null, STATS_COMPLETE boolean not null, DEL_COUNT number(10,0) not null, MOVE_COUNT number(10,0) not null, AGGR_GROUP_ID number(19,0) not null, DATE_DIMENSION_ID number(19,0) not null, TIME_DIMENSION_ID number(19,0) not null, AGGR_PORTLET_ID number(19,0) not null, primary key (ID), constraint UK_UP_PORTLET_LAYOUT_AGGR__AGGR_GROUP_ID_AGGR_INTERVAL_d87ae2b8 unique (AGGR_GROUP_ID, DATE_DIMENSION_ID, AGGR_INTERVAL, TIME_DIMENSION_ID, AGGR_PORTLET_ID))
create table UP_QUARTER_DETAIL (QUARTER_ID number(19,0) not null, QUARTER_END varchar2(255 char) not null, QUARTER_NUMBER number(10,0) not null, QUARTER_START varchar2(255 char) not null, primary key (QUARTER_ID), constraint UK_UP_QUARTER_DETAIL__QUARTER_END_QUARTER_NUMBER_QUARTER_START unique (QUARTER_END, QUARTER_NUMBER, QUARTER_START))
create table UP_SEARCH_REQ_AGGR (ID number(19,0) not null, DURATION number(10,0) not null, AGGR_INTERVAL varchar2(255 char) not null, STATS_COMPLETE boolean not null, SEARCH_COUNT number(10,0) not null, SEARCH_TERM varchar2(255 char) not null, AGGR_GROUP_ID number(19,0) not null, DATE_DIMENSION_ID number(19,0) not null, TIME_DIMENSION_ID number(19,0) not null, primary key (ID), constraint UK_UP_SEARCH_REQ_AGGR__AGGR_GROUP_ID_AGGR_INTERVAL_DAT_5af11b00 unique (AGGR_GROUP_ID, DATE_DIMENSION_ID, AGGR_INTERVAL, TIME_DIMENSION_ID, SEARCH_TERM))
create table UP_TAB_RENDER_AGGR (ID number(19,0) not null, DURATION number(10,0) not null, AGGR_INTERVAL varchar2(255 char) not null, STATS_COMPLETE boolean not null, TIME_COUNT number(10,0) not null, GEOMETRIC_MEAN_TIME binary_double not null, MAX_TIME binary_double not null, MEAN_TIME binary_double not null, MIN_TIME binary_double not null, POPULATION_VARIANCE_TIME binary_double not null, SECOND_MOMENT_TIME binary_double not null, STD_DEVIATION_TIME binary_double not null, CM_MAX_N number(19,0), CM_MAX_VALUE binary_double, CM_MIN_N number(19,0), CM_MIN_VALUE binary_double, CM_2MMNT_M2 binary_double, CM_1MMNT_DEV binary_double, CM_1MMNT_M1 binary_double, CM_1MMNT_N number(19,0), CM_1MMNT_NDEV binary_double, CM_SUM_N number(19,0), CM_SUM_VALUE binary_double, CM_SUMOLOGS_N number(10,0), CM_SUMOLOGS_VALUE binary_double, CM_SUMOSQRS_N number(19,0), CM_SUMOSQRS_VALUE binary_double, SUM_TIME binary_double not null, SUM_OF_LOGS_TIME binary_double not null, SUMSQ_TIME binary_double not null, VARIANCE_TIME binary_double not null, AGGR_GROUP_ID number(19,0) not null, DATE_DIMENSION_ID number(19,0) not null, TIME_DIMENSION_ID number(19,0) not null, AGGR_TAB_ID number(19,0) not null, primary key (ID), constraint UK_UP_TAB_RENDER_AGGR__AGGR_GROUP_ID_AGGR_INTERVAL_AGG_03a5afba unique (AGGR_GROUP_ID, DATE_DIMENSION_ID, AGGR_INTERVAL, TIME_DIMENSION_ID, AGGR_TAB_ID))
create table UP_TIME_DIMENSION (TIME_ID number(19,0) not null, TD_FIVE_MINUTE_INCREMENT number(10,0) not null, TD_HOUR number(10,0) not null, TD_MINUTE number(10,0) not null, TD_TIME date not null, primary key (TIME_ID), constraint UK_UP_TIME_DIMENSION__TD_TIME unique (TD_TIME))
create table UP_UNIQUE_STR (UNIQUE_STR_ID number(19,0) not null, primary key (UNIQUE_STR_ID))
create table UP_UNIQUE_STR_SEGMENT (UNIQUE_STR_SEGMENT_ID number(19,0) not null, UNIQUE_STR_ID number(19,0) not null, primary key (UNIQUE_STR_SEGMENT_ID))
create table UP_UNIQUE_STR_SEGMENT__UIDS (UNIQUE_STR_SEGMENT_ID number(19,0) not null, UNIQUE_STR varchar2(255 char) not null, primary key (UNIQUE_STR_SEGMENT_ID, UNIQUE_STR))
-- AggrEventsDb drop
drop sequence if exists UP_ACADEMIC_TERM_DETAIL_SEQ
drop sequence if exists UP_AGGR_GROUP_MAPPING_SEQ
drop sequence if exists UP_AGGR_PORTLET_MAPPING_SEQ
drop sequence if exists UP_AGGR_TAB_MAPPING_SEQ
drop sequence if exists UP_CONCURRENT_USER_AGGR_SEQ
drop sequence if exists UP_DATE_DIMENSION_SEQ
drop sequence if exists UP_EVENT_AGGR_CONF_GROUPS_SEQ
drop sequence if exists UP_EVENT_AGGR_CONF_INTRVL_SEQ
drop sequence if exists UP_EVENT_AGGR_STATUS_SEQ
drop sequence if exists UP_EVENT_SESSION_SEQ
drop sequence if exists UP_LOGIN_EVENT_AGGR_SEQ
drop sequence if exists UP_PORTLET_EXEC_AGGR_SEQ
drop sequence if exists UP_PORTLET_LAYOUT_AGGR_SEQ
drop sequence if exists UP_QUARTER_DETAIL_SEQ
drop sequence if exists UP_SEARCH_REQ_AGGR_SEQ
drop sequence if exists UP_TAB_RENDER_AGGR_SEQ
drop sequence if exists UP_TIME_DIMENSION_SEQ
drop sequence if exists UP_UNIQUE_STR_SEGMENT_SEQ
drop sequence if exists UP_UNIQUE_STR_SEQ
drop table if exists UP_ACADEMIC_TERM_DETAIL cascade constraints
drop table if exists UP_AGGR_GROUP_MAPPING cascade constraints
drop table if exists UP_AGGR_PORTLET_MAPPING cascade constraints
drop table if exists UP_AGGR_TAB_MAPPING cascade constraints
drop table if exists UP_CONCURRENT_USER_AGGR cascade constraints
drop table if exists UP_DATE_DIMENSION cascade constraints
drop table if exists UP_EVENT_AGGR_CONF_GROUPS cascade constraints
drop table if exists UP_EVENT_AGGR_CONF_GROUPS_EXC cascade constraints
drop table if exists UP_EVENT_AGGR_CONF_GROUPS_INC cascade constraints
drop table if exists UP_EVENT_AGGR_CONF_INTRVL cascade constraints
drop table if exists UP_EVENT_AGGR_CONF_INTRVL_EXC cascade constraints
drop table if exists UP_EVENT_AGGR_CONF_INTRVL_INC cascade constraints
drop table if exists UP_EVENT_AGGR_STATUS cascade constraints
drop table if exists UP_EVENT_SESSION cascade constraints
drop table if exists UP_EVENT_SESSION_GROUPS cascade constraints
drop table if exists UP_LOGIN_EVENT_AGGR cascade constraints
drop table if exists UP_PORTLET_EXEC_AGGR cascade constraints
drop table if exists UP_PORTLET_LAYOUT_AGGR cascade constraints
drop table if exists UP_QUARTER_DETAIL cascade constraints
drop table if exists UP_SEARCH_REQ_AGGR cascade constraints
drop table if exists UP_TAB_RENDER_AGGR cascade constraints
drop table if exists UP_TIME_DIMENSION cascade constraints
drop table if exists UP_UNIQUE_STR cascade constraints
drop table if exists UP_UNIQUE_STR_SEGMENT cascade constraints
drop table if exists UP_UNIQUE_STR_SEGMENT__UIDS cascade constraints
-- tables.xml create
create index IDX_UP_GROUP_MEMBERSHIP__KEY on UP_GROUP_MEMBERSHIP (MEMBER_KEY, MEMBER_SERVICE, MEMBER_IS_GROUP)
create index IDX_UP_LAYOUT_STRUCT__USER on UP_LAYOUT_STRUCT (USER_ID)
create index UPG_GROUP_NAME_IDX on UP_GROUP (GROUP_NAME)
create index UPPERM_IDX__ACTIVITY on UP_PERMISSION (ACTIVITY)
create index UPPERM_IDX__OWNER on UP_PERMISSION (OWNER)
create index UPPERM_IDX__PETYPE on UP_PERMISSION (PERMISSION_TYPE)
create index UPPERM_IDX__PRKEY on UP_PERMISSION (PRINCIPAL_KEY)
create index UPPERM_IDX__PRTYPE on UP_PERMISSION (PRINCIPAL_TYPE)
create index UPPERM_IDX__TARGET on UP_PERMISSION (TARGET)
create table UP_CACHE_BATCH (SERVER_ID varchar2(36 char) not null, BATCH number(10,0) not null, PART number(10,0) not null, DATA long raw not null, primary key (SERVER_ID, BATCH, PART))
create table UP_CACHE_SERVER (SERVER_ID varchar2(36 char) not null, LAST_BATCH number(10,0) not null, HEARTBEAT number(10,0) not null, primary key (SERVER_ID))
create table UP_ENTITY_CACHE_INVALIDATION (ENTITY_TYPE_ID number(10,0) not null, ENTITY_KEY varchar2(240 char) not null, INVALIDATION_TIME timestamp(6) not null, ENTITY_CACHE_ID number(10,0) not null, primary key (ENTITY_TYPE_ID, ENTITY_KEY))
create table UP_ENTITY_LOCK (ENTITY_TYPE_ID number(10,0) not null, ENTITY_KEY varchar2(240 char) not null, LOCK_TYPE number(10,0) not null, EXPIRATION_TIME timestamp(6) not null, LOCK_OWNER varchar2(240 char) not null, primary key (ENTITY_TYPE_ID, ENTITY_KEY, LOCK_OWNER, EXPIRATION_TIME))
create table UP_ENTITY_TYPE (ENTITY_TYPE_ID number(10,0) not null, ENTITY_TYPE_NAME varchar2(255 char), DESCRIPTIVE_NAME varchar2(255 char), primary key (ENTITY_TYPE_ID), constraint UPET_NAME_UNQ unique (ENTITY_TYPE_NAME))
create table UP_GROUP (GROUP_ID varchar2(240 char) not null, CREATOR_ID varchar2(240 char) not null, ENTITY_TYPE_ID number(10,0) not null, GROUP_NAME varchar2(255 char) not null, DESCRIPTION varchar2(255 char), primary key (GROUP_ID))
create table UP_GROUP_MEMBERSHIP (GROUP_ID varchar2(200 char) not null, MEMBER_SERVICE varchar2(80 char) not null, MEMBER_KEY varchar2(200 char) not null, MEMBER_IS_GROUP varchar2(1 char) not null, primary key (GROUP_ID, MEMBER_SERVICE, MEMBER_KEY, MEMBER_IS_GROUP))
create table UP_JGROUPS_SERVER (ADDRESS varchar2(200 char) not null, NAME varchar2(200 char), CLUSTER_NAME varchar2(200 char) not null, IP varchar2(200 char) not null, COORD boolean, primary key (ADDRESS))
create table UP_LAYOUT_PARAM (USER_ID number(10,0) not null, LAYOUT_ID number(10,0) not null, STRUCT_ID number(10,0) not null, STRUCT_PARM_NM varchar2(35 char) not null, STRUCT_PARM_VAL varchar2(2000 char) not null, primary key (USER_ID, LAYOUT_ID, STRUCT_ID, STRUCT_PARM_NM))
create table UP_LAYOUT_STRUCT (USER_ID number(10,0) not null, LAYOUT_ID number(10,0) not null, STRUCT_ID number(10,0) not null, NEXT_STRUCT_ID number(10,0), CHLD_STRUCT_ID number(10,0), EXTERNAL_ID varchar2(64 char), CHAN_ID number(10,0), NAME varchar2(35 char), TYPE varchar2(35 char), HIDDEN varchar2(1 char), IMMUTABLE varchar2(1 char), UNREMOVABLE varchar2(1 char), primary key (LAYOUT_ID, USER_ID, STRUCT_ID))
create table UP_PERMISSION (OWNER varchar2(255 char), PRINCIPAL_TYPE number(10,0), PRINCIPAL_KEY varchar2(255 char), ACTIVITY varchar2(255 char), TARGET varchar2(255 char), PERMISSION_TYPE varchar2(255 char), EFFECTIVE timestamp(6), EXPIRES timestamp(6))
create table UP_SEQUENCE (SEQUENCE_NAME varchar2(255 char) not null, SEQUENCE_VALUE number(10,0), primary key (SEQUENCE_NAME))
create table UP_USER (USER_ID number(10,0) not null, USER_NAME varchar2(100 char), USER_DFLT_LAY_ID number(10,0), NEXT_STRUCT_ID number(10,0), LST_CHAN_UPDT_DT timestamp(6), primary key (USER_ID), constraint UPU_USER_NAME unique (USER_NAME))
create table UP_USER_LAYOUT (LAYOUT_ID number(10,0) not null, USER_ID number(10,0) not null, LAYOUT_TITLE varchar2(15 char), INIT_STRUCT_ID number(10,0), primary key (LAYOUT_ID, USER_ID))
create table UP_USER_LOCALE (USER_ID number(10,0) not null, LOCALE varchar2(64 char) not null, PRIORITY number(10,0), primary key (USER_ID, LOCALE))
create table UP_USER_PROFILE (USER_ID number(10,0) not null, PROFILE_ID number(10,0) not null, PROFILE_FNAME varchar2(50 char) not null, PROFILE_NAME varchar2(50 char), DESCRIPTION varchar2(100 char), LAYOUT_ID number(10,0), STRUCTURE_SS_ID number(10,0), THEME_SS_ID number(10,0), primary key (USER_ID, PROFILE_ID))
-- tables.xml drop
drop table if exists UP_CACHE_BATCH cascade constraints
drop table if exists UP_CACHE_SERVER cascade constraints
drop table if exists UP_ENTITY_CACHE_INVALIDATION cascade constraints
drop table if exists UP_ENTITY_LOCK cascade constraints
drop table if exists UP_ENTITY_TYPE cascade constraints
drop table if exists UP_GROUP cascade constraints
drop table if exists UP_GROUP_MEMBERSHIP cascade constraints
drop table if exists UP_JGROUPS_SERVER cascade constraints
drop table if exists UP_LAYOUT_PARAM cascade constraints
drop table if exists UP_LAYOUT_STRUCT cascade constraints
drop table if exists UP_PERMISSION cascade constraints
drop table if exists UP_SEQUENCE cascade constraints
drop table if exists UP_USER cascade constraints
drop table if exists UP_USER_LAYOUT cascade constraints
drop table if exists UP_USER_LOCALE cascade constraints
drop table if exists UP_USER_PROFILE cascade constraints
