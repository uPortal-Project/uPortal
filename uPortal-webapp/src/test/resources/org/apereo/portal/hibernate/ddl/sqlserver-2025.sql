-- PortalDb create
alter table UP_DLM_EVALUATOR_PAREN add constraint FK_UP_DLM_EVALUATOR_PAREN__CHILD_EVAL_ID foreign key (CHILD_EVAL_ID) references UP_DLM_EVALUATOR
alter table UP_DLM_EVALUATOR_PAREN add constraint FK_UP_DLM_EVALUATOR_PAREN__PAREN_EVAL_ID foreign key (PAREN_EVAL_ID) references UP_DLM_EVALUATOR
alter table UP_DLM_EVALUATOR_PAREN add constraint UK_UP_DLM_EVALUATOR_PAREN__CHILD_EVAL_ID unique (CHILD_EVAL_ID)
alter table UP_MESSAGE add constraint UK_UP_MESSAGE__CODE_LOCALE unique (CODE, LOCALE)
alter table UP_MUTEX add constraint UK_UP_MUTEX__MUTEX_NAME unique (MUTEX_NAME)
alter table UP_PAGS_GROUP add constraint UK_UP_PAGS_GROUP__NAME unique (NAME)
alter table UP_PAGS_GROUP_MEMBERS add constraint FK_UP_PAGS_GROUP_MEMBERS__PAGS_GROUP_ID foreign key (PAGS_GROUP_ID) references UP_PAGS_GROUP
alter table UP_PAGS_GROUP_MEMBERS add constraint FK_UP_PAGS_GROUP_MEMBERS__PAGS_GROUP_MEMBER_ID foreign key (PAGS_GROUP_MEMBER_ID) references UP_PAGS_GROUP
alter table UP_PAGS_TEST add constraint FK_UP_PAGS_TEST__PAGS_TEST_GROUP_ID foreign key (PAGS_TEST_GROUP_ID) references UP_PAGS_TEST_GROUP
alter table UP_PAGS_TEST_GROUP add constraint FK_UP_PAGS_TEST_GROUP__PAGS_GROUP_ID foreign key (PAGS_GROUP_ID) references UP_PAGS_GROUP
alter table UP_PERMISSION_ACTIVITY add constraint FK_UP_PERMISSION_ACTIVITY__OWNER_ID foreign key (OWNER_ID) references UP_PERMISSION_OWNER
alter table UP_PERMISSION_ACTIVITY add constraint UK_UP_PERMISSION_ACTIVITY__ACTIVITY_FNAME unique (ACTIVITY_FNAME)
alter table UP_PERMISSION_ACTIVITY add constraint UK_UP_PERMISSION_ACTIVITY__ACTIVITY_NAME unique (ACTIVITY_NAME)
alter table UP_PERMISSION_OWNER add constraint UK_UP_PERMISSION_OWNER__OWNER_FNAME unique (OWNER_FNAME)
alter table UP_PERSON_ATTR add constraint FK_UP_PERSON_ATTR__USER_DIR_ID foreign key (USER_DIR_ID) references UP_PERSON_DIR
alter table UP_PERSON_ATTR_VALUES add constraint FK_UP_PERSON_ATTR_VALUES__ATTR_ID foreign key (ATTR_ID) references UP_PERSON_ATTR
alter table UP_PERSON_DIR add constraint UK_UP_PERSON_DIR__USER_NAME unique (USER_NAME)
alter table UP_PORTAL_COOKIES add constraint UK_UP_PORTAL_COOKIES__COOKIE_VALUE unique (COOKIE_VALUE)
alter table UP_PORTLET_COOKIES add constraint FK_UP_PORTLET_COOKIES__PORTAL_COOKIE_ID foreign key (PORTAL_COOKIE_ID) references UP_PORTAL_COOKIES
alter table UP_PORTLET_COOKIES add constraint FK_UP_PORTLET_COOKIES__portalCookie_PORTAL_COOKIE_ID foreign key (portalCookie_PORTAL_COOKIE_ID) references UP_PORTAL_COOKIES
alter table UP_PORTLET_COOKIES add constraint UK_UP_PORTLET_COOKIES__COOKIE_NAME_PORTAL_COOKIE_ID unique (PORTAL_COOKIE_ID, COOKIE_NAME)
alter table UP_PORTLET_DEF add constraint FK_UP_PORTLET_DEF__PORTLET_PREFS_ID foreign key (PORTLET_PREFS_ID) references UP_PORTLET_PREFS
alter table UP_PORTLET_DEF add constraint FK_UP_PORTLET_DEF__PORTLET_TYPE_ID foreign key (PORTLET_TYPE_ID) references UP_PORTLET_TYPE
alter table UP_PORTLET_DEF add constraint UK_UP_PORTLET_DEF__PORTLET_FNAME unique (PORTLET_FNAME)
alter table UP_PORTLET_DEF add constraint UK_UP_PORTLET_DEF__PORTLET_NAME unique (PORTLET_NAME)
alter table UP_PORTLET_DEF add constraint UK_UP_PORTLET_DEF__PORTLET_PREFS_ID unique (PORTLET_PREFS_ID)
alter table UP_PORTLET_DEF_MDATA add constraint FK_UP_PORTLET_DEF_MDATA__PORTLET_ID foreign key (PORTLET_ID) references UP_PORTLET_DEF
alter table UP_PORTLET_DEF_PARAM add constraint FK_UP_PORTLET_DEF_PARAM__PORTLET_DEF_ID foreign key (PORTLET_DEF_ID) references UP_PORTLET_DEF
alter table UP_PORTLET_ENT add constraint FK_UP_PORTLET_ENT__PORTLET_DEF_ID foreign key (PORTLET_DEF_ID) references UP_PORTLET_DEF
alter table UP_PORTLET_ENT add constraint FK_UP_PORTLET_ENT__PORTLET_PREFS_ID foreign key (PORTLET_PREFS_ID) references UP_PORTLET_PREFS
alter table UP_PORTLET_ENT add constraint UK_UP_PORTLET_ENT__LAYOUT_NODE_ID_USER_ID unique (LAYOUT_NODE_ID, USER_ID)
alter table UP_PORTLET_ENT add constraint UK_UP_PORTLET_ENT__PORTLET_PREFS_ID unique (PORTLET_PREFS_ID)
alter table UP_PORTLET_ENT__STATES add constraint FK_UP_PORTLET_ENT__STATES__PORTLET_ENT_ID foreign key (PORTLET_ENT_ID) references UP_PORTLET_ENT
alter table UP_PORTLET_ENT__STATES add constraint FK_UP_PORTLET_ENT__STATES__STYLESHEET_DESCRIPTOR_ID foreign key (STYLESHEET_DESCRIPTOR_ID) references UP_SS_DESC
alter table UP_PORTLET_LIFECYCLE add constraint FK_UP_PORTLET_LIFECYCLE__PORTLET_DEF_ID foreign key (PORTLET_DEF_ID) references UP_PORTLET_DEF
alter table UP_PORTLET_LIST add constraint UK_UP_PORTLET_LIST__NAME_OWNER_USERNAME unique (OWNER_USERNAME, NAME)
alter table UP_PORTLET_LIST_ITEM add constraint FK_UP_PORTLET_LIST_ITEM__LIST_ID foreign key (LIST_ID) references UP_PORTLET_LIST
alter table UP_PORTLET_LIST_ITEM add constraint UK_UP_PORTLET_LIST_ITEM__ENTITY_ID_LIST_ID unique (LIST_ID, ENTITY_ID)
alter table UP_PORTLET_LIST_ITEM add constraint UK_UP_PORTLET_LIST_ITEM__ENTITY_ID_LIST_ID_LIST_ORDER unique (LIST_ID, LIST_ORDER, ENTITY_ID)
alter table UP_PORTLET_PREF add constraint FK_UP_PORTLET_PREF__PORTLET_PREFS_ID foreign key (PORTLET_PREFS_ID) references UP_PORTLET_PREFS
alter table UP_PORTLET_PREF_VALUES add constraint FK_UP_PORTLET_PREF_VALUES__PORTLET_PREF_ID foreign key (PORTLET_PREF_ID) references UP_PORTLET_PREF
alter table UP_PORTLET_RATING add constraint FK_UP_PORTLET_RATING__PORTLET_ID foreign key (PORTLET_ID) references UP_PORTLET_DEF
alter table UP_PORTLET_TYPE add constraint UK_UP_PORTLET_TYPE__TYPE_NAME unique (TYPE_NAME)
alter table UP_PROFILE_SELECTION add constraint UK_UP_PROFILE_SELECTION__USERNAME unique (USERNAME)
alter table UP_SS_DESC add constraint UK_UP_SS_DESC__SS_NAME unique (SS_NAME)
alter table UP_SS_DESC_LAY_ATTR add constraint FK_UP_SS_DESC_LAY_ATTR__SS_DESC_ID foreign key (SS_DESC_ID) references UP_SS_DESC
alter table UP_SS_DESC_LAY_ATTR_ELMS add constraint FK_UP_SS_DESC_LAY_ATTR_ELMS__ATTR_ID foreign key (ATTR_ID) references UP_SS_DESC_LAY_ATTR
alter table UP_SS_DESC_OUTPUT_PROP add constraint FK_UP_SS_DESC_OUTPUT_PROP__SS_DESC_ID foreign key (SS_DESC_ID) references UP_SS_DESC
alter table UP_SS_DESC_PARAM add constraint FK_UP_SS_DESC_PARAM__SS_DESC_ID foreign key (SS_DESC_ID) references UP_SS_DESC
alter table UP_SS_USER_PREF add constraint FK_UP_SS_USER_PREF__UP_SS_DESCRIPTOR_ID foreign key (UP_SS_DESCRIPTOR_ID) references UP_SS_DESC
alter table UP_SS_USER_PREF add constraint UK_UP_SS_USER_PREF__PROFILE_ID_UP_SS_DESCRIPTOR_ID_USER_ID unique (PROFILE_ID, UP_SS_DESCRIPTOR_ID, USER_ID)
alter table UP_SS_USER_PREF_LAY_ATTR add constraint FK_UP_SS_USER_PREF_LAY_ATTR__SS_USER_PREF_ID foreign key (SS_USER_PREF_ID) references UP_SS_USER_PREF
alter table UP_SS_USER_PREF_LAY_ATTR_VAL add constraint FK_UP_SS_USER_PREF_LAY_ATTR_VAL__UP_SS_USER_PREF_LAY_ATTR_ID foreign key (UP_SS_USER_PREF_LAY_ATTR_ID) references UP_SS_USER_PREF_LAY_ATTR
alter table UP_SS_USER_PREF_OUTPUT_PROP add constraint FK_UP_SS_USER_PREF_OUTPUT_PROP__SS_USER_PREF_ID foreign key (SS_USER_PREF_ID) references UP_SS_USER_PREF
alter table UP_SS_USER_PREF_PARAM add constraint FK_UP_SS_USER_PREF_PARAM__SS_USER_PREF_ID foreign key (SS_USER_PREF_ID) references UP_SS_USER_PREF
alter table UP_TENANT add constraint UK_UP_TENANT__TENANT_FNAME unique (TENANT_FNAME)
alter table UP_TENANT add constraint UK_UP_TENANT__TENANT_NAME unique (TENANT_NAME)
alter table UP_TENANT_ATTRIBUTES add constraint FK_UP_TENANT_ATTRIBUTES__TENANT_ID foreign key (TENANT_ID) references UP_TENANT
alter table UP_VERSION add constraint UK_UP_VERSION__PRODUCT unique (PRODUCT)
create clustered index CX_UP_SS_USER_PREF_LAY_ATTR_VAL__UP_SS_USER_PREF_LAY_ATTR_ID on UP_SS_USER_PREF_LAY_ATTR_VAL (UP_SS_USER_PREF_LAY_ATTR_ID)
create clustered index CX_UP_SS_USER_PREF_OUTPUT_PROP__SS_USER_PREF_ID on UP_SS_USER_PREF_OUTPUT_PROP (SS_USER_PREF_ID)
create clustered index CX_UP_SS_USER_PREF_PARAM__SS_USER_PREF_ID on UP_SS_USER_PREF_PARAM (SS_USER_PREF_ID)
create clustered index CX_UP_TENANT_ATTRIBUTES__TENANT_ID on UP_TENANT_ATTRIBUTES (TENANT_ID)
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
create table UP_DLM_EVALUATOR (EVALUATOR_TYPE nvarchar(31) not null, EVALUATOR_ID bigint not null, ENTITY_VERSION bigint not null, DESCRIPTION nvarchar(255), FRAGMENT_NAME nvarchar(255), OWNER_ID nvarchar(255), PRECEDENCE float(53), ATTRIBUTE_MODE int, ATTRIBUTE_NAME nvarchar(255), ATTRIBUTE_VALUE nvarchar(255), EVALUATOR_MODE int, GROUP_KEY nvarchar(255), GROUP_NAME nvarchar(255), PROFILE_FNAME nvarchar(255), PAREN_TYPE int, primary key (EVALUATOR_ID))
create table UP_DLM_EVALUATOR_PAREN (PAREN_EVAL_ID bigint not null, CHILD_EVAL_ID bigint not null, EVAL_INDEX int not null, primary key (PAREN_EVAL_ID, EVAL_INDEX))
create table UP_JGROUPS_AUTH (SERVICE_NAME nvarchar(100) not null, RANDOM_TOKEN nvarchar(4000), primary key (SERVICE_NAME))
create table UP_MESSAGE (ID bigint not null, CODE nvarchar(128) not null, LOCALE nvarchar(64) not null, VALUE nvarchar(1024) not null, primary key (ID))
create table UP_MUTEX (MUTEX_ID bigint not null, ENTITY_VERSION bigint not null, LOCK_UPDATE datetime2(6) not null, LOCK_END datetime2(6) not null, LOCK_START datetime2(6) not null, LOCKED bit not null, MUTEX_NAME nvarchar(200) not null, PREV_SERVER_ID nvarchar(200), SERVER_ID nvarchar(200), primary key (MUTEX_ID))
create table UP_PAGS_GROUP (PAGS_GROUP_ID bigint not null, DESCRIPTION nvarchar(500), ENTITY_VERSION bigint not null, NAME nvarchar(500) not null, primary key (PAGS_GROUP_ID))
create table UP_PAGS_GROUP_MEMBERS (PAGS_GROUP_ID bigint not null, PAGS_GROUP_MEMBER_ID bigint not null, primary key (PAGS_GROUP_ID, PAGS_GROUP_MEMBER_ID))
create table UP_PAGS_TEST (PAGS_TEST_ID bigint not null, ATTRIBUTE_NAME nvarchar(500), ENTITY_VERSION bigint not null, TEST_VALUE nvarchar(500), TESTER_CLASS nvarchar(500), PAGS_TEST_GROUP_ID bigint not null, primary key (PAGS_TEST_ID))
create table UP_PAGS_TEST_GROUP (PAGS_TEST_GROUP_ID bigint not null, ENTITY_VERSION bigint not null, PAGS_GROUP_ID bigint not null, primary key (PAGS_TEST_GROUP_ID))
create table UP_PERMISSION_ACTIVITY (ACTIVITY_ID bigint not null, ACTIVITY_DESCRIPTION nvarchar(255), ENTITY_VERSION bigint not null, ACTIVITY_FNAME nvarchar(128) not null, ACTIVITY_NAME nvarchar(128) not null, OWNER_TARGET_PROVIDER nvarchar(255) not null, OWNER_ID bigint, primary key (ACTIVITY_ID))
create table UP_PERMISSION_OWNER (OWNER_ID bigint not null, OWNER_DESCRIPTION nvarchar(255), ENTITY_VERSION bigint not null, OWNER_FNAME nvarchar(128) not null, OWNER_NAME nvarchar(128) not null, primary key (OWNER_ID))
create table UP_PERSON_ATTR (id int not null, ENTITY_VERSION bigint not null, ATTR_NAME nvarchar(255) not null, USER_DIR_ID bigint not null, primary key (id))
create table UP_PERSON_ATTR_VALUES (ATTR_ID int not null, ATTR_VALUE nvarchar(255), VALUE_ORDER int not null, primary key (ATTR_ID, VALUE_ORDER))
create table UP_PERSON_DIR (USER_DIR_ID bigint not null, ENTITY_VERSION bigint not null, LST_PSWD_CGH_DT datetime2(6), USER_NAME nvarchar(100) not null, ENCRPTD_PSWD nvarchar(256), primary key (USER_DIR_ID))
create table UP_PORTAL_COOKIES (PORTAL_COOKIE_ID bigint not null, CREATED datetime2(6) not null, ENTITY_VERSION bigint not null, EXPIRES datetime2(6) not null, COOKIE_VALUE nvarchar(100) not null, primary key (PORTAL_COOKIE_ID))
create table UP_PORTLET_COOKIES (PORTLET_COOKIE_ID bigint not null, COOKIE_COMMENT nvarchar(1000), COOKIE_DOMAIN nvarchar(500), ENTITY_VERSION bigint not null, EXPIRES datetime2(6) not null, COOKIE_NAME nvarchar(500) not null, COOKIE_PATH nvarchar(1000), SECURE bit not null, COOKIE_VALUE nvarchar(1000) not null, VERSION int not null, portalCookie_PORTAL_COOKIE_ID bigint, PORTAL_COOKIE_ID bigint, primary key (PORTLET_COOKIE_ID))
create table UP_PORTLET_DEF (PORTLET_DEF_ID bigint not null, ACTION_TIMEOUT int, PORTLET_DESC nvarchar(255), ENTITY_VERSION bigint not null, EVENT_TIMEOUT int, PORTLET_FNAME nvarchar(255) not null, PORTLET_NAME nvarchar(128) not null, PORTLET_FRAMEWORK bit not null, PORTLET_APPLICATION_NAME nvarchar(255) not null, PORTLET_WEBAPP_NAME nvarchar(255), AVG_RATING float(53), RENDER_TIMEOUT int, RESOURCE_TIMEOUT int, PORTLET_TIMEOUT int not null, PORTLET_TITLE nvarchar(128) not null, AVG_RATING_USER_COUNT bigint, PORTLET_PREFS_ID bigint not null, PORTLET_TYPE_ID int not null, primary key (PORTLET_DEF_ID))
create table UP_PORTLET_DEF_MDATA (PORTLET_ID bigint not null, PORTLET_DESC nvarchar(255), PORTLET_NAME nvarchar(128), PORTLET_TITLE nvarchar(128), LOCALE nvarchar(64) not null, primary key (PORTLET_ID, LOCALE))
create table UP_PORTLET_DEF_PARAM (PARAM_ID bigint not null, PARAM_DESC nvarchar(255), PARAM_NAME nvarchar(255) not null, PARAM_VAL nvarchar(2000), PORTLET_DEF_ID bigint not null, primary key (PARAM_ID))
create table UP_PORTLET_ENT (PORTLET_ENT_ID bigint not null, ENTITY_VERSION bigint not null, LAYOUT_NODE_ID nvarchar(255) not null, USER_ID int not null, PORTLET_DEF_ID bigint not null, PORTLET_PREFS_ID bigint not null, primary key (PORTLET_ENT_ID))
create table UP_PORTLET_ENT__STATES (PORTLET_ENT_ID bigint not null, WINDOW_STATE nvarchar(255), STYLESHEET_DESCRIPTOR_ID bigint not null, primary key (PORTLET_ENT_ID, STYLESHEET_DESCRIPTOR_ID))
create table UP_PORTLET_LIFECYCLE (ENTRY_ID bigint not null, ENTRY_DATE datetime2(6), LIFECYCLE_STATE_ID int, USER_ID int, PORTLET_DEF_ID bigint not null, primary key (ENTRY_ID))
create table UP_PORTLET_LIST (ID nvarchar(255) not null, CREATED_BY nvarchar(255) not null, CREATED_ON datetime2(6) not null, NAME nvarchar(255) not null, OWNER_USERNAME nvarchar(255) not null, UPDATED_BY nvarchar(255) not null, UPDATED_ON datetime2(6) not null, primary key (ID))
create table UP_PORTLET_LIST_ITEM (ID nvarchar(255) not null, ENTITY_ID nvarchar(255) not null, LIST_ORDER int not null, LIST_ID nvarchar(255) not null, primary key (ID))
create table UP_PORTLET_PREF (PORTLET_PREF_ID bigint not null, ENTITY_VERSION bigint not null, PREF_NAME nvarchar(max), NULL_VALUES bit not null, READ_ONLY bit not null, PORTLET_PREFS_ID bigint, PREF_ORDER int, primary key (PORTLET_PREF_ID))
create table UP_PORTLET_PREFS (PORTLET_PREFS_ID bigint not null, ENTITY_VERSION bigint not null, primary key (PORTLET_PREFS_ID))
create table UP_PORTLET_PREF_VALUES (PORTLET_PREF_ID bigint not null, PREF_VALUE nvarchar(max), VALUE_ORDER int not null, primary key (PORTLET_PREF_ID, VALUE_ORDER))
create table UP_PORTLET_RATING (USER_NAME nvarchar(255) not null, RATING int, REVIEW nvarchar(160), PORTLET_ID bigint not null, primary key (PORTLET_ID, USER_NAME))
create table UP_PORTLET_TYPE (TYPE_ID int not null, TYPE_DEF_URI nvarchar(255) not null, TYPE_DESCR nvarchar(2000), ENTITY_VERSION bigint not null, TYPE_NAME nvarchar(70), primary key (TYPE_ID))
create table UP_PROFILE_SELECTION (SELECTION_ID int not null, ENTITY_VERSION bigint not null, PROFILE_FNAME nvarchar(70) not null, USERNAME nvarchar(70) not null, primary key (SELECTION_ID))
create table UP_SS_DESC (SS_DESC_ID bigint not null, DESCRIPTION nvarchar(2000), ENTITY_VERSION bigint not null, SS_NAME nvarchar(100) not null, STYLESHEET nvarchar(2000) not null, URL_SYNTAX_HELPER_NAME nvarchar(100), primary key (SS_DESC_ID))
create table UP_SS_DESC_LAY_ATTR (SS_DESC_LAYOUT_ATTR_ID bigint not null, DEFAULT_VALUE nvarchar(500), DESCRIPTION nvarchar(2000), DATA_NAME nvarchar(100) not null, PERSISTENCE_SCOPE nvarchar(255) not null, ENTITY_VERSION bigint not null, SS_DESC_ID bigint not null, primary key (SS_DESC_LAYOUT_ATTR_ID))
create table UP_SS_DESC_LAY_ATTR_ELMS (ATTR_ID bigint not null, ELEMENT_NAME nvarchar(255))
create table UP_SS_DESC_OUTPUT_PROP (SS_DESC_LAYOUT_ATTR_ID bigint not null, DEFAULT_VALUE nvarchar(500), DESCRIPTION nvarchar(2000), DATA_NAME nvarchar(100) not null, PERSISTENCE_SCOPE nvarchar(255) not null, ENTITY_VERSION bigint not null, SS_DESC_ID bigint not null, primary key (SS_DESC_LAYOUT_ATTR_ID))
create table UP_SS_DESC_PARAM (SS_DESC_PARAM_ID bigint not null, DEFAULT_VALUE nvarchar(500), DESCRIPTION nvarchar(2000), DATA_NAME nvarchar(100) not null, PERSISTENCE_SCOPE nvarchar(255) not null, ENTITY_VERSION bigint not null, SS_DESC_ID bigint not null, primary key (SS_DESC_PARAM_ID))
create table UP_SS_USER_PREF (SS_USER_PREF_ID bigint not null, ENTITY_VERSION bigint not null, PROFILE_ID int not null, USER_ID int not null, UP_SS_DESCRIPTOR_ID bigint not null, primary key (SS_USER_PREF_ID))
create table UP_SS_USER_PREF_LAY_ATTR (UP_SS_USER_PREF_LAY_ATTR_ID bigint not null, ENTITY_VERSION bigint not null, NODE_ID nvarchar(200) not null, SS_USER_PREF_ID bigint not null, primary key (UP_SS_USER_PREF_LAY_ATTR_ID))
create table UP_SS_USER_PREF_LAY_ATTR_VAL (UP_SS_USER_PREF_LAY_ATTR_ID bigint not null, ATTR_VALUE nvarchar(2000) not null, ATTR_NAME nvarchar(500) not null, primary key nonclustered (UP_SS_USER_PREF_LAY_ATTR_ID, ATTR_NAME))
create table UP_SS_USER_PREF_OUTPUT_PROP (SS_USER_PREF_ID bigint not null, PROP_VALUE nvarchar(2000) not null, PROP_NAME nvarchar(500) not null, primary key nonclustered (SS_USER_PREF_ID, PROP_NAME))
create table UP_SS_USER_PREF_PARAM (SS_USER_PREF_ID bigint not null, PARAM_VALUE nvarchar(2000) not null, PARAM_NAME nvarchar(500) not null, primary key nonclustered (SS_USER_PREF_ID, PARAM_NAME))
create table UP_TENANT (TENANT_ID bigint not null, TENANT_FNAME nvarchar(128) not null, TENANT_NAME nvarchar(255) not null, primary key (TENANT_ID))
create table UP_TENANT_ATTRIBUTES (TENANT_ID bigint not null, ATTR_VALUE nvarchar(2000) not null, ATTR_NAME nvarchar(500) not null, primary key nonclustered (TENANT_ID, ATTR_NAME))
create table UP_VERSION (VERSION_ID bigint not null, ENTITY_VERSION bigint not null, LOCAL_VER int, MAJOR_VER int not null, MINOR_VER int not null, PATCH_VER int not null, PRODUCT nvarchar(128) not null, primary key (VERSION_ID))
create unique nonclustered index UK_UP_SS_DESC_LAY_ATTR_ELMS__ATTR_ID_ELEMENT_NAME on UP_SS_DESC_LAY_ATTR_ELMS (ATTR_ID, ELEMENT_NAME) where ELEMENT_NAME is not null
-- PortalDb drop
alter table UP_DLM_EVALUATOR_PAREN drop constraint if exists FK_UP_DLM_EVALUATOR_PAREN__CHILD_EVAL_ID
alter table UP_DLM_EVALUATOR_PAREN drop constraint if exists FK_UP_DLM_EVALUATOR_PAREN__PAREN_EVAL_ID
alter table UP_PAGS_GROUP_MEMBERS drop constraint if exists FK_UP_PAGS_GROUP_MEMBERS__PAGS_GROUP_ID
alter table UP_PAGS_GROUP_MEMBERS drop constraint if exists FK_UP_PAGS_GROUP_MEMBERS__PAGS_GROUP_MEMBER_ID
alter table UP_PAGS_TEST drop constraint if exists FK_UP_PAGS_TEST__PAGS_TEST_GROUP_ID
alter table UP_PAGS_TEST_GROUP drop constraint if exists FK_UP_PAGS_TEST_GROUP__PAGS_GROUP_ID
alter table UP_PERMISSION_ACTIVITY drop constraint if exists FK_UP_PERMISSION_ACTIVITY__OWNER_ID
alter table UP_PERSON_ATTR drop constraint if exists FK_UP_PERSON_ATTR__USER_DIR_ID
alter table UP_PERSON_ATTR_VALUES drop constraint if exists FK_UP_PERSON_ATTR_VALUES__ATTR_ID
alter table UP_PORTLET_COOKIES drop constraint if exists FK_UP_PORTLET_COOKIES__PORTAL_COOKIE_ID
alter table UP_PORTLET_COOKIES drop constraint if exists FK_UP_PORTLET_COOKIES__portalCookie_PORTAL_COOKIE_ID
alter table UP_PORTLET_DEF drop constraint if exists FK_UP_PORTLET_DEF__PORTLET_PREFS_ID
alter table UP_PORTLET_DEF drop constraint if exists FK_UP_PORTLET_DEF__PORTLET_TYPE_ID
alter table UP_PORTLET_DEF_MDATA drop constraint if exists FK_UP_PORTLET_DEF_MDATA__PORTLET_ID
alter table UP_PORTLET_DEF_PARAM drop constraint if exists FK_UP_PORTLET_DEF_PARAM__PORTLET_DEF_ID
alter table UP_PORTLET_ENT drop constraint if exists FK_UP_PORTLET_ENT__PORTLET_DEF_ID
alter table UP_PORTLET_ENT drop constraint if exists FK_UP_PORTLET_ENT__PORTLET_PREFS_ID
alter table UP_PORTLET_ENT__STATES drop constraint if exists FK_UP_PORTLET_ENT__STATES__PORTLET_ENT_ID
alter table UP_PORTLET_ENT__STATES drop constraint if exists FK_UP_PORTLET_ENT__STATES__STYLESHEET_DESCRIPTOR_ID
alter table UP_PORTLET_LIFECYCLE drop constraint if exists FK_UP_PORTLET_LIFECYCLE__PORTLET_DEF_ID
alter table UP_PORTLET_LIST_ITEM drop constraint if exists FK_UP_PORTLET_LIST_ITEM__LIST_ID
alter table UP_PORTLET_PREF drop constraint if exists FK_UP_PORTLET_PREF__PORTLET_PREFS_ID
alter table UP_PORTLET_PREF_VALUES drop constraint if exists FK_UP_PORTLET_PREF_VALUES__PORTLET_PREF_ID
alter table UP_PORTLET_RATING drop constraint if exists FK_UP_PORTLET_RATING__PORTLET_ID
alter table UP_SS_DESC_LAY_ATTR drop constraint if exists FK_UP_SS_DESC_LAY_ATTR__SS_DESC_ID
alter table UP_SS_DESC_LAY_ATTR_ELMS drop constraint if exists FK_UP_SS_DESC_LAY_ATTR_ELMS__ATTR_ID
alter table UP_SS_DESC_OUTPUT_PROP drop constraint if exists FK_UP_SS_DESC_OUTPUT_PROP__SS_DESC_ID
alter table UP_SS_DESC_PARAM drop constraint if exists FK_UP_SS_DESC_PARAM__SS_DESC_ID
alter table UP_SS_USER_PREF drop constraint if exists FK_UP_SS_USER_PREF__UP_SS_DESCRIPTOR_ID
alter table UP_SS_USER_PREF_LAY_ATTR drop constraint if exists FK_UP_SS_USER_PREF_LAY_ATTR__SS_USER_PREF_ID
alter table UP_SS_USER_PREF_LAY_ATTR_VAL drop constraint if exists FK_UP_SS_USER_PREF_LAY_ATTR_VAL__UP_SS_USER_PREF_LAY_ATTR_ID
alter table UP_SS_USER_PREF_OUTPUT_PROP drop constraint if exists FK_UP_SS_USER_PREF_OUTPUT_PROP__SS_USER_PREF_ID
alter table UP_SS_USER_PREF_PARAM drop constraint if exists FK_UP_SS_USER_PREF_PARAM__SS_USER_PREF_ID
alter table UP_TENANT_ATTRIBUTES drop constraint if exists FK_UP_TENANT_ATTRIBUTES__TENANT_ID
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
drop table if exists UP_DLM_EVALUATOR
drop table if exists UP_DLM_EVALUATOR_PAREN
drop table if exists UP_JGROUPS_AUTH
drop table if exists UP_MESSAGE
drop table if exists UP_MUTEX
drop table if exists UP_PAGS_GROUP
drop table if exists UP_PAGS_GROUP_MEMBERS
drop table if exists UP_PAGS_TEST
drop table if exists UP_PAGS_TEST_GROUP
drop table if exists UP_PERMISSION_ACTIVITY
drop table if exists UP_PERMISSION_OWNER
drop table if exists UP_PERSON_ATTR
drop table if exists UP_PERSON_ATTR_VALUES
drop table if exists UP_PERSON_DIR
drop table if exists UP_PORTAL_COOKIES
drop table if exists UP_PORTLET_COOKIES
drop table if exists UP_PORTLET_DEF
drop table if exists UP_PORTLET_DEF_MDATA
drop table if exists UP_PORTLET_DEF_PARAM
drop table if exists UP_PORTLET_ENT
drop table if exists UP_PORTLET_ENT__STATES
drop table if exists UP_PORTLET_LIFECYCLE
drop table if exists UP_PORTLET_LIST
drop table if exists UP_PORTLET_LIST_ITEM
drop table if exists UP_PORTLET_PREF
drop table if exists UP_PORTLET_PREFS
drop table if exists UP_PORTLET_PREF_VALUES
drop table if exists UP_PORTLET_RATING
drop table if exists UP_PORTLET_TYPE
drop table if exists UP_PROFILE_SELECTION
drop table if exists UP_SS_DESC
drop table if exists UP_SS_DESC_LAY_ATTR
drop table if exists UP_SS_DESC_LAY_ATTR_ELMS
drop table if exists UP_SS_DESC_OUTPUT_PROP
drop table if exists UP_SS_DESC_PARAM
drop table if exists UP_SS_USER_PREF
drop table if exists UP_SS_USER_PREF_LAY_ATTR
drop table if exists UP_SS_USER_PREF_LAY_ATTR_VAL
drop table if exists UP_SS_USER_PREF_OUTPUT_PROP
drop table if exists UP_SS_USER_PREF_PARAM
drop table if exists UP_TENANT
drop table if exists UP_TENANT_ATTRIBUTES
drop table if exists UP_VERSION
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
create table UP_ANALYTICS_EVENTS (EVENT_ID bigint not null, EVENT_DATA nvarchar(max) not null, SESSION_ID nvarchar(500) not null, EVENT_TYPE nvarchar(200) not null, SERVER_ID nvarchar(200) not null, TIMESTAMP datetime2(6) not null, USER_NAME nvarchar(100) not null, primary key (EVENT_ID))
create table UP_RAW_EVENTS (EVENT_ID bigint not null, AGGREGATED bit, ERROR_AGGR bit, EVENT_DATA nvarchar(max) not null, SESSION_ID nvarchar(500) not null, EVENT_TYPE nvarchar(200) not null, SERVER_ID nvarchar(200) not null, TIMESTAMP datetime2(6) not null, USER_NAME nvarchar(100) not null, primary key (EVENT_ID))
-- RawEventsDb drop
drop sequence if exists UP_ANALYTICS_EVENTS_SEQ
drop sequence if exists UP_RAW_EVENTS_SEQ
drop table if exists UP_ANALYTICS_EVENTS
drop table if exists UP_RAW_EVENTS
-- AggrEventsDb create
alter table UP_ACADEMIC_TERM_DETAIL add constraint UK_UP_ACADEMIC_TERM_DETAIL__TERM_END_TERM_START unique (TERM_END, TERM_START)
alter table UP_AGGR_GROUP_MAPPING add constraint UK_UP_AGGR_GROUP_MAPPING__GROUP_NAME_GROUP_SERVICE unique (GROUP_NAME, GROUP_SERVICE)
alter table UP_AGGR_PORTLET_MAPPING add constraint UK_UP_AGGR_PORTLET_MAPPING__PORTLET_FNAME unique (PORTLET_FNAME)
alter table UP_AGGR_TAB_MAPPING add constraint UK_UP_AGGR_TAB_MAPPING__FRAGMENT_NAME_TAB_NAME unique (FRAGMENT_NAME, TAB_NAME)
alter table UP_CONCURRENT_USER_AGGR add constraint FK_UP_CONCURRENT_USER_AGGR__AGGR_GROUP_ID foreign key (AGGR_GROUP_ID) references UP_AGGR_GROUP_MAPPING
alter table UP_CONCURRENT_USER_AGGR add constraint FK_UP_CONCURRENT_USER_AGGR__DATE_DIMENSION_ID foreign key (DATE_DIMENSION_ID) references UP_DATE_DIMENSION
alter table UP_CONCURRENT_USER_AGGR add constraint FK_UP_CONCURRENT_USER_AGGR__TIME_DIMENSION_ID foreign key (TIME_DIMENSION_ID) references UP_TIME_DIMENSION
alter table UP_CONCURRENT_USER_AGGR add constraint FK_UP_CONCURRENT_USER_AGGR__UNIQUE_STRINGS_ID foreign key (UNIQUE_STRINGS_ID) references UP_UNIQUE_STR
alter table UP_CONCURRENT_USER_AGGR add constraint UK_UP_CONCURRENT_USER_AGGR__AGGR_GROUP_ID_AGGR_INTERVA_6d51c5a1 unique (AGGR_GROUP_ID, DATE_DIMENSION_ID, AGGR_INTERVAL, TIME_DIMENSION_ID)
alter table UP_DATE_DIMENSION add constraint UK_UP_DATE_DIMENSION__DD_DATE unique (DD_DATE)
alter table UP_EVENT_AGGR_CONF_GROUPS add constraint UK_UP_EVENT_AGGR_CONF_GROUPS__AGGREGATOR_TYPE unique (AGGREGATOR_TYPE)
alter table UP_EVENT_AGGR_CONF_GROUPS_EXC add constraint FK_UP_EVENT_AGGR_CONF_GROUPS_EXC__GROUP_ID foreign key (GROUP_ID) references UP_AGGR_GROUP_MAPPING
alter table UP_EVENT_AGGR_CONF_GROUPS_EXC add constraint FK_UP_EVENT_AGGR_CONF_GROUPS_EXC__UP_EVENT_AGGR_CONF_GROUPS_ID foreign key (UP_EVENT_AGGR_CONF_GROUPS_ID) references UP_EVENT_AGGR_CONF_GROUPS
alter table UP_EVENT_AGGR_CONF_GROUPS_INC add constraint FK_UP_EVENT_AGGR_CONF_GROUPS_INC__GROUP_ID foreign key (GROUP_ID) references UP_AGGR_GROUP_MAPPING
alter table UP_EVENT_AGGR_CONF_GROUPS_INC add constraint FK_UP_EVENT_AGGR_CONF_GROUPS_INC__UP_EVENT_AGGR_CONF_GROUPS_ID foreign key (UP_EVENT_AGGR_CONF_GROUPS_ID) references UP_EVENT_AGGR_CONF_GROUPS
alter table UP_EVENT_AGGR_CONF_INTRVL add constraint UK_UP_EVENT_AGGR_CONF_INTRVL__AGGREGATOR_TYPE unique (AGGREGATOR_TYPE)
alter table UP_EVENT_AGGR_CONF_INTRVL_EXC add constraint FK_UP_EVENT_AGGR_CONF_INTRVL_EXC__UP_EVENT_AGGR_CONF_INTRVL_ID foreign key (UP_EVENT_AGGR_CONF_INTRVL_ID) references UP_EVENT_AGGR_CONF_INTRVL
alter table UP_EVENT_AGGR_CONF_INTRVL_INC add constraint FK_UP_EVENT_AGGR_CONF_INTRVL_INC__UP_EVENT_AGGR_CONF_INTRVL_ID foreign key (UP_EVENT_AGGR_CONF_INTRVL_ID) references UP_EVENT_AGGR_CONF_INTRVL
alter table UP_EVENT_AGGR_STATUS add constraint UK_UP_EVENT_AGGR_STATUS__PROCESSING_TYPE unique (PROCESSING_TYPE)
alter table UP_EVENT_SESSION add constraint UK_UP_EVENT_SESSION__SESSION_ID unique (SESSION_ID)
alter table UP_EVENT_SESSION_GROUPS add constraint FK_UP_EVENT_SESSION_GROUPS__GROUP_ID foreign key (GROUP_ID) references UP_AGGR_GROUP_MAPPING
alter table UP_EVENT_SESSION_GROUPS add constraint FK_UP_EVENT_SESSION_GROUPS__UP_EVENT_SESSION_ID foreign key (UP_EVENT_SESSION_ID) references UP_EVENT_SESSION
alter table UP_LOGIN_EVENT_AGGR add constraint FK_UP_LOGIN_EVENT_AGGR__AGGR_GROUP_ID foreign key (AGGR_GROUP_ID) references UP_AGGR_GROUP_MAPPING
alter table UP_LOGIN_EVENT_AGGR add constraint FK_UP_LOGIN_EVENT_AGGR__DATE_DIMENSION_ID foreign key (DATE_DIMENSION_ID) references UP_DATE_DIMENSION
alter table UP_LOGIN_EVENT_AGGR add constraint FK_UP_LOGIN_EVENT_AGGR__TIME_DIMENSION_ID foreign key (TIME_DIMENSION_ID) references UP_TIME_DIMENSION
alter table UP_LOGIN_EVENT_AGGR add constraint FK_UP_LOGIN_EVENT_AGGR__UNIQUE_STRINGS_ID foreign key (UNIQUE_STRINGS_ID) references UP_UNIQUE_STR
alter table UP_LOGIN_EVENT_AGGR add constraint UK_UP_LOGIN_EVENT_AGGR__AGGR_GROUP_ID_AGGR_INTERVAL_DA_ed91d300 unique (AGGR_GROUP_ID, DATE_DIMENSION_ID, AGGR_INTERVAL, TIME_DIMENSION_ID)
alter table UP_PORTLET_EXEC_AGGR add constraint FK_UP_PORTLET_EXEC_AGGR__AGGR_GROUP_ID foreign key (AGGR_GROUP_ID) references UP_AGGR_GROUP_MAPPING
alter table UP_PORTLET_EXEC_AGGR add constraint FK_UP_PORTLET_EXEC_AGGR__AGGR_PORTLET_ID foreign key (AGGR_PORTLET_ID) references UP_AGGR_PORTLET_MAPPING
alter table UP_PORTLET_EXEC_AGGR add constraint FK_UP_PORTLET_EXEC_AGGR__DATE_DIMENSION_ID foreign key (DATE_DIMENSION_ID) references UP_DATE_DIMENSION
alter table UP_PORTLET_EXEC_AGGR add constraint FK_UP_PORTLET_EXEC_AGGR__TIME_DIMENSION_ID foreign key (TIME_DIMENSION_ID) references UP_TIME_DIMENSION
alter table UP_PORTLET_EXEC_AGGR add constraint UK_UP_PORTLET_EXEC_AGGR__AGGR_GROUP_ID_AGGR_INTERVAL_A_c2860ef4 unique (AGGR_GROUP_ID, DATE_DIMENSION_ID, AGGR_INTERVAL, TIME_DIMENSION_ID, AGGR_PORTLET_ID, EXECUTION_TYPE)
alter table UP_PORTLET_LAYOUT_AGGR add constraint FK_UP_PORTLET_LAYOUT_AGGR__AGGR_GROUP_ID foreign key (AGGR_GROUP_ID) references UP_AGGR_GROUP_MAPPING
alter table UP_PORTLET_LAYOUT_AGGR add constraint FK_UP_PORTLET_LAYOUT_AGGR__AGGR_PORTLET_ID foreign key (AGGR_PORTLET_ID) references UP_AGGR_PORTLET_MAPPING
alter table UP_PORTLET_LAYOUT_AGGR add constraint FK_UP_PORTLET_LAYOUT_AGGR__DATE_DIMENSION_ID foreign key (DATE_DIMENSION_ID) references UP_DATE_DIMENSION
alter table UP_PORTLET_LAYOUT_AGGR add constraint FK_UP_PORTLET_LAYOUT_AGGR__TIME_DIMENSION_ID foreign key (TIME_DIMENSION_ID) references UP_TIME_DIMENSION
alter table UP_PORTLET_LAYOUT_AGGR add constraint UK_UP_PORTLET_LAYOUT_AGGR__AGGR_GROUP_ID_AGGR_INTERVAL_d87ae2b8 unique (AGGR_GROUP_ID, DATE_DIMENSION_ID, AGGR_INTERVAL, TIME_DIMENSION_ID, AGGR_PORTLET_ID)
alter table UP_QUARTER_DETAIL add constraint UK_UP_QUARTER_DETAIL__QUARTER_END_QUARTER_NUMBER_QUARTER_START unique (QUARTER_END, QUARTER_NUMBER, QUARTER_START)
alter table UP_SEARCH_REQ_AGGR add constraint FK_UP_SEARCH_REQ_AGGR__AGGR_GROUP_ID foreign key (AGGR_GROUP_ID) references UP_AGGR_GROUP_MAPPING
alter table UP_SEARCH_REQ_AGGR add constraint FK_UP_SEARCH_REQ_AGGR__DATE_DIMENSION_ID foreign key (DATE_DIMENSION_ID) references UP_DATE_DIMENSION
alter table UP_SEARCH_REQ_AGGR add constraint FK_UP_SEARCH_REQ_AGGR__TIME_DIMENSION_ID foreign key (TIME_DIMENSION_ID) references UP_TIME_DIMENSION
alter table UP_SEARCH_REQ_AGGR add constraint UK_UP_SEARCH_REQ_AGGR__AGGR_GROUP_ID_AGGR_INTERVAL_DAT_5af11b00 unique (AGGR_GROUP_ID, DATE_DIMENSION_ID, AGGR_INTERVAL, TIME_DIMENSION_ID, SEARCH_TERM)
alter table UP_TAB_RENDER_AGGR add constraint FK_UP_TAB_RENDER_AGGR__AGGR_GROUP_ID foreign key (AGGR_GROUP_ID) references UP_AGGR_GROUP_MAPPING
alter table UP_TAB_RENDER_AGGR add constraint FK_UP_TAB_RENDER_AGGR__AGGR_TAB_ID foreign key (AGGR_TAB_ID) references UP_AGGR_TAB_MAPPING
alter table UP_TAB_RENDER_AGGR add constraint FK_UP_TAB_RENDER_AGGR__DATE_DIMENSION_ID foreign key (DATE_DIMENSION_ID) references UP_DATE_DIMENSION
alter table UP_TAB_RENDER_AGGR add constraint FK_UP_TAB_RENDER_AGGR__TIME_DIMENSION_ID foreign key (TIME_DIMENSION_ID) references UP_TIME_DIMENSION
alter table UP_TAB_RENDER_AGGR add constraint UK_UP_TAB_RENDER_AGGR__AGGR_GROUP_ID_AGGR_INTERVAL_AGG_03a5afba unique (AGGR_GROUP_ID, DATE_DIMENSION_ID, AGGR_INTERVAL, TIME_DIMENSION_ID, AGGR_TAB_ID)
alter table UP_TIME_DIMENSION add constraint UK_UP_TIME_DIMENSION__TD_TIME unique (TD_TIME)
alter table UP_UNIQUE_STR_SEGMENT add constraint FK_UP_UNIQUE_STR_SEGMENT__UNIQUE_STR_ID foreign key (UNIQUE_STR_ID) references UP_UNIQUE_STR
alter table UP_UNIQUE_STR_SEGMENT__UIDS add constraint FK_UP_UNIQUE_STR_SEGMENT__UIDS__UNIQUE_STR_SEGMENT_ID foreign key (UNIQUE_STR_SEGMENT_ID) references UP_UNIQUE_STR_SEGMENT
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
create table UP_ACADEMIC_TERM_DETAIL (TERM_ID bigint not null, TERM_END datetime2(6) not null, TERM_START datetime2(6) not null, TERM_NAME nvarchar(255) not null, primary key (TERM_ID))
create table UP_AGGR_GROUP_MAPPING (ID bigint not null, GROUP_NAME nvarchar(200) not null, GROUP_SERVICE nvarchar(200) not null, primary key (ID))
create table UP_AGGR_PORTLET_MAPPING (ID bigint not null, PORTLET_FNAME nvarchar(255) not null, PORTLET_NAME nvarchar(128) not null, primary key (ID))
create table UP_AGGR_TAB_MAPPING (ID bigint not null, FRAGMENT_NAME nvarchar(200) not null, TAB_NAME nvarchar(200) not null, primary key (ID))
create table UP_CONCURRENT_USER_AGGR (ID bigint not null, DURATION int not null, AGGR_INTERVAL nvarchar(255) not null, CONCURRENT_USERS int not null, AGGR_GROUP_ID bigint not null, DATE_DIMENSION_ID bigint not null, TIME_DIMENSION_ID bigint not null, UNIQUE_STRINGS_ID bigint, primary key (ID))
create table UP_DATE_DIMENSION (DATE_ID bigint not null, DD_DATE date not null, DD_DAY int not null, DD_MONTH int not null, DD_QUARTER int not null, DD_TERM nvarchar(200), DD_WEEK int not null, DD_YEAR int not null, primary key (DATE_ID))
create table UP_EVENT_AGGR_CONF_GROUPS (ID bigint not null, AGGREGATOR_TYPE nvarchar(255) not null, ENTITY_VERSION bigint not null, primary key (ID))
create table UP_EVENT_AGGR_CONF_GROUPS_EXC (UP_EVENT_AGGR_CONF_GROUPS_ID bigint not null, GROUP_ID bigint not null, primary key (UP_EVENT_AGGR_CONF_GROUPS_ID, GROUP_ID))
create table UP_EVENT_AGGR_CONF_GROUPS_INC (UP_EVENT_AGGR_CONF_GROUPS_ID bigint not null, GROUP_ID bigint not null, primary key (UP_EVENT_AGGR_CONF_GROUPS_ID, GROUP_ID))
create table UP_EVENT_AGGR_CONF_INTRVL (ID bigint not null, AGGREGATOR_TYPE nvarchar(255) not null, ENTITY_VERSION bigint not null, primary key (ID))
create table UP_EVENT_AGGR_CONF_INTRVL_EXC (UP_EVENT_AGGR_CONF_INTRVL_ID bigint not null, AGGR_INTERVAL nvarchar(255) not null, primary key (UP_EVENT_AGGR_CONF_INTRVL_ID, AGGR_INTERVAL))
create table UP_EVENT_AGGR_CONF_INTRVL_INC (UP_EVENT_AGGR_CONF_INTRVL_ID bigint not null, AGGR_INTERVAL nvarchar(255) not null, primary key (UP_EVENT_AGGR_CONF_INTRVL_ID, AGGR_INTERVAL))
create table UP_EVENT_AGGR_STATUS (ID bigint not null, ENTITY_VERSION bigint not null, LAST_END datetime2(6), LAST_EVENT_DATE datetime2(6), LAST_START datetime2(6), PROCESSING_TYPE nvarchar(255) not null, SERVER_NAME nvarchar(200), primary key (ID))
create table UP_EVENT_SESSION (ID bigint not null, SESSION_ID nvarchar(500) not null, LAST_ACCESSED datetime2(6) not null, primary key (ID))
create table UP_EVENT_SESSION_GROUPS (UP_EVENT_SESSION_ID bigint not null, GROUP_ID bigint not null, primary key (UP_EVENT_SESSION_ID, GROUP_ID))
create table UP_LOGIN_EVENT_AGGR (ID bigint not null, DURATION int not null, AGGR_INTERVAL nvarchar(255) not null, LOGIN_COUNT int not null, UNIQUE_LOGIN_COUNT int not null, AGGR_GROUP_ID bigint not null, DATE_DIMENSION_ID bigint not null, TIME_DIMENSION_ID bigint not null, UNIQUE_STRINGS_ID bigint, primary key (ID))
create table UP_PORTLET_EXEC_AGGR (ID bigint not null, DURATION int not null, AGGR_INTERVAL nvarchar(255) not null, STATS_COMPLETE bit not null, TIME_COUNT int not null, GEOMETRIC_MEAN_TIME float(53) not null, MAX_TIME float(53) not null, MEAN_TIME float(53) not null, MIN_TIME float(53) not null, POPULATION_VARIANCE_TIME float(53) not null, SECOND_MOMENT_TIME float(53) not null, STD_DEVIATION_TIME float(53) not null, CM_MAX_N bigint, CM_MAX_VALUE float(53), CM_MIN_N bigint, CM_MIN_VALUE float(53), CM_2MMNT_M2 float(53), CM_1MMNT_DEV float(53), CM_1MMNT_M1 float(53), CM_1MMNT_N bigint, CM_1MMNT_NDEV float(53), CM_SUM_N bigint, CM_SUM_VALUE float(53), CM_SUMOLOGS_N int, CM_SUMOLOGS_VALUE float(53), CM_SUMOSQRS_N bigint, CM_SUMOSQRS_VALUE float(53), SUM_TIME float(53) not null, SUM_OF_LOGS_TIME float(53) not null, SUMSQ_TIME float(53) not null, VARIANCE_TIME float(53) not null, EXECUTION_TYPE nvarchar(50) not null, AGGR_GROUP_ID bigint not null, DATE_DIMENSION_ID bigint not null, TIME_DIMENSION_ID bigint not null, AGGR_PORTLET_ID bigint not null, primary key (ID))
create table UP_PORTLET_LAYOUT_AGGR (ID bigint not null, DURATION int not null, AGGR_INTERVAL nvarchar(255) not null, ADD_COUNT int not null, STATS_COMPLETE bit not null, DEL_COUNT int not null, MOVE_COUNT int not null, AGGR_GROUP_ID bigint not null, DATE_DIMENSION_ID bigint not null, TIME_DIMENSION_ID bigint not null, AGGR_PORTLET_ID bigint not null, primary key (ID))
create table UP_QUARTER_DETAIL (QUARTER_ID bigint not null, QUARTER_END nvarchar(255) not null, QUARTER_NUMBER int not null, QUARTER_START nvarchar(255) not null, primary key (QUARTER_ID))
create table UP_SEARCH_REQ_AGGR (ID bigint not null, DURATION int not null, AGGR_INTERVAL nvarchar(255) not null, STATS_COMPLETE bit not null, SEARCH_COUNT int not null, SEARCH_TERM nvarchar(255) not null, AGGR_GROUP_ID bigint not null, DATE_DIMENSION_ID bigint not null, TIME_DIMENSION_ID bigint not null, primary key (ID))
create table UP_TAB_RENDER_AGGR (ID bigint not null, DURATION int not null, AGGR_INTERVAL nvarchar(255) not null, STATS_COMPLETE bit not null, TIME_COUNT int not null, GEOMETRIC_MEAN_TIME float(53) not null, MAX_TIME float(53) not null, MEAN_TIME float(53) not null, MIN_TIME float(53) not null, POPULATION_VARIANCE_TIME float(53) not null, SECOND_MOMENT_TIME float(53) not null, STD_DEVIATION_TIME float(53) not null, CM_MAX_N bigint, CM_MAX_VALUE float(53), CM_MIN_N bigint, CM_MIN_VALUE float(53), CM_2MMNT_M2 float(53), CM_1MMNT_DEV float(53), CM_1MMNT_M1 float(53), CM_1MMNT_N bigint, CM_1MMNT_NDEV float(53), CM_SUM_N bigint, CM_SUM_VALUE float(53), CM_SUMOLOGS_N int, CM_SUMOLOGS_VALUE float(53), CM_SUMOSQRS_N bigint, CM_SUMOSQRS_VALUE float(53), SUM_TIME float(53) not null, SUM_OF_LOGS_TIME float(53) not null, SUMSQ_TIME float(53) not null, VARIANCE_TIME float(53) not null, AGGR_GROUP_ID bigint not null, DATE_DIMENSION_ID bigint not null, TIME_DIMENSION_ID bigint not null, AGGR_TAB_ID bigint not null, primary key (ID))
create table UP_TIME_DIMENSION (TIME_ID bigint not null, TD_FIVE_MINUTE_INCREMENT int not null, TD_HOUR int not null, TD_MINUTE int not null, TD_TIME time(6) not null, primary key (TIME_ID))
create table UP_UNIQUE_STR (UNIQUE_STR_ID bigint not null, primary key (UNIQUE_STR_ID))
create table UP_UNIQUE_STR_SEGMENT (UNIQUE_STR_SEGMENT_ID bigint not null, UNIQUE_STR_ID bigint not null, primary key (UNIQUE_STR_SEGMENT_ID))
create table UP_UNIQUE_STR_SEGMENT__UIDS (UNIQUE_STR_SEGMENT_ID bigint not null, UNIQUE_STR nvarchar(255) not null, primary key (UNIQUE_STR_SEGMENT_ID, UNIQUE_STR))
create unique nonclustered index UK_UP_CONCURRENT_USER_AGGR__UNIQUE_STRINGS_ID on UP_CONCURRENT_USER_AGGR (UNIQUE_STRINGS_ID) where UNIQUE_STRINGS_ID is not null
create unique nonclustered index UK_UP_LOGIN_EVENT_AGGR__UNIQUE_STRINGS_ID on UP_LOGIN_EVENT_AGGR (UNIQUE_STRINGS_ID) where UNIQUE_STRINGS_ID is not null
-- AggrEventsDb drop
alter table UP_CONCURRENT_USER_AGGR drop constraint if exists FK_UP_CONCURRENT_USER_AGGR__AGGR_GROUP_ID
alter table UP_CONCURRENT_USER_AGGR drop constraint if exists FK_UP_CONCURRENT_USER_AGGR__DATE_DIMENSION_ID
alter table UP_CONCURRENT_USER_AGGR drop constraint if exists FK_UP_CONCURRENT_USER_AGGR__TIME_DIMENSION_ID
alter table UP_CONCURRENT_USER_AGGR drop constraint if exists FK_UP_CONCURRENT_USER_AGGR__UNIQUE_STRINGS_ID
alter table UP_EVENT_AGGR_CONF_GROUPS_EXC drop constraint if exists FK_UP_EVENT_AGGR_CONF_GROUPS_EXC__GROUP_ID
alter table UP_EVENT_AGGR_CONF_GROUPS_EXC drop constraint if exists FK_UP_EVENT_AGGR_CONF_GROUPS_EXC__UP_EVENT_AGGR_CONF_GROUPS_ID
alter table UP_EVENT_AGGR_CONF_GROUPS_INC drop constraint if exists FK_UP_EVENT_AGGR_CONF_GROUPS_INC__GROUP_ID
alter table UP_EVENT_AGGR_CONF_GROUPS_INC drop constraint if exists FK_UP_EVENT_AGGR_CONF_GROUPS_INC__UP_EVENT_AGGR_CONF_GROUPS_ID
alter table UP_EVENT_AGGR_CONF_INTRVL_EXC drop constraint if exists FK_UP_EVENT_AGGR_CONF_INTRVL_EXC__UP_EVENT_AGGR_CONF_INTRVL_ID
alter table UP_EVENT_AGGR_CONF_INTRVL_INC drop constraint if exists FK_UP_EVENT_AGGR_CONF_INTRVL_INC__UP_EVENT_AGGR_CONF_INTRVL_ID
alter table UP_EVENT_SESSION_GROUPS drop constraint if exists FK_UP_EVENT_SESSION_GROUPS__GROUP_ID
alter table UP_EVENT_SESSION_GROUPS drop constraint if exists FK_UP_EVENT_SESSION_GROUPS__UP_EVENT_SESSION_ID
alter table UP_LOGIN_EVENT_AGGR drop constraint if exists FK_UP_LOGIN_EVENT_AGGR__AGGR_GROUP_ID
alter table UP_LOGIN_EVENT_AGGR drop constraint if exists FK_UP_LOGIN_EVENT_AGGR__DATE_DIMENSION_ID
alter table UP_LOGIN_EVENT_AGGR drop constraint if exists FK_UP_LOGIN_EVENT_AGGR__TIME_DIMENSION_ID
alter table UP_LOGIN_EVENT_AGGR drop constraint if exists FK_UP_LOGIN_EVENT_AGGR__UNIQUE_STRINGS_ID
alter table UP_PORTLET_EXEC_AGGR drop constraint if exists FK_UP_PORTLET_EXEC_AGGR__AGGR_GROUP_ID
alter table UP_PORTLET_EXEC_AGGR drop constraint if exists FK_UP_PORTLET_EXEC_AGGR__AGGR_PORTLET_ID
alter table UP_PORTLET_EXEC_AGGR drop constraint if exists FK_UP_PORTLET_EXEC_AGGR__DATE_DIMENSION_ID
alter table UP_PORTLET_EXEC_AGGR drop constraint if exists FK_UP_PORTLET_EXEC_AGGR__TIME_DIMENSION_ID
alter table UP_PORTLET_LAYOUT_AGGR drop constraint if exists FK_UP_PORTLET_LAYOUT_AGGR__AGGR_GROUP_ID
alter table UP_PORTLET_LAYOUT_AGGR drop constraint if exists FK_UP_PORTLET_LAYOUT_AGGR__AGGR_PORTLET_ID
alter table UP_PORTLET_LAYOUT_AGGR drop constraint if exists FK_UP_PORTLET_LAYOUT_AGGR__DATE_DIMENSION_ID
alter table UP_PORTLET_LAYOUT_AGGR drop constraint if exists FK_UP_PORTLET_LAYOUT_AGGR__TIME_DIMENSION_ID
alter table UP_SEARCH_REQ_AGGR drop constraint if exists FK_UP_SEARCH_REQ_AGGR__AGGR_GROUP_ID
alter table UP_SEARCH_REQ_AGGR drop constraint if exists FK_UP_SEARCH_REQ_AGGR__DATE_DIMENSION_ID
alter table UP_SEARCH_REQ_AGGR drop constraint if exists FK_UP_SEARCH_REQ_AGGR__TIME_DIMENSION_ID
alter table UP_TAB_RENDER_AGGR drop constraint if exists FK_UP_TAB_RENDER_AGGR__AGGR_GROUP_ID
alter table UP_TAB_RENDER_AGGR drop constraint if exists FK_UP_TAB_RENDER_AGGR__AGGR_TAB_ID
alter table UP_TAB_RENDER_AGGR drop constraint if exists FK_UP_TAB_RENDER_AGGR__DATE_DIMENSION_ID
alter table UP_TAB_RENDER_AGGR drop constraint if exists FK_UP_TAB_RENDER_AGGR__TIME_DIMENSION_ID
alter table UP_UNIQUE_STR_SEGMENT drop constraint if exists FK_UP_UNIQUE_STR_SEGMENT__UNIQUE_STR_ID
alter table UP_UNIQUE_STR_SEGMENT__UIDS drop constraint if exists FK_UP_UNIQUE_STR_SEGMENT__UIDS__UNIQUE_STR_SEGMENT_ID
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
drop table if exists UP_ACADEMIC_TERM_DETAIL
drop table if exists UP_AGGR_GROUP_MAPPING
drop table if exists UP_AGGR_PORTLET_MAPPING
drop table if exists UP_AGGR_TAB_MAPPING
drop table if exists UP_CONCURRENT_USER_AGGR
drop table if exists UP_DATE_DIMENSION
drop table if exists UP_EVENT_AGGR_CONF_GROUPS
drop table if exists UP_EVENT_AGGR_CONF_GROUPS_EXC
drop table if exists UP_EVENT_AGGR_CONF_GROUPS_INC
drop table if exists UP_EVENT_AGGR_CONF_INTRVL
drop table if exists UP_EVENT_AGGR_CONF_INTRVL_EXC
drop table if exists UP_EVENT_AGGR_CONF_INTRVL_INC
drop table if exists UP_EVENT_AGGR_STATUS
drop table if exists UP_EVENT_SESSION
drop table if exists UP_EVENT_SESSION_GROUPS
drop table if exists UP_LOGIN_EVENT_AGGR
drop table if exists UP_PORTLET_EXEC_AGGR
drop table if exists UP_PORTLET_LAYOUT_AGGR
drop table if exists UP_QUARTER_DETAIL
drop table if exists UP_SEARCH_REQ_AGGR
drop table if exists UP_TAB_RENDER_AGGR
drop table if exists UP_TIME_DIMENSION
drop table if exists UP_UNIQUE_STR
drop table if exists UP_UNIQUE_STR_SEGMENT
drop table if exists UP_UNIQUE_STR_SEGMENT__UIDS
-- tables.xml create
alter table UP_ENTITY_TYPE add constraint UPET_NAME_UNQ unique (ENTITY_TYPE_NAME)
alter table UP_USER add constraint UPU_USER_NAME unique (USER_NAME)
create index IDX_UP_GROUP_MEMBERSHIP__KEY on UP_GROUP_MEMBERSHIP (MEMBER_KEY, MEMBER_SERVICE, MEMBER_IS_GROUP)
create index IDX_UP_LAYOUT_STRUCT__USER on UP_LAYOUT_STRUCT (USER_ID)
create index UPG_GROUP_NAME_IDX on UP_GROUP (GROUP_NAME)
create index UPPERM_IDX__ACTIVITY on UP_PERMISSION (ACTIVITY)
create index UPPERM_IDX__OWNER on UP_PERMISSION (OWNER)
create index UPPERM_IDX__PETYPE on UP_PERMISSION (PERMISSION_TYPE)
create index UPPERM_IDX__PRKEY on UP_PERMISSION (PRINCIPAL_KEY)
create index UPPERM_IDX__PRTYPE on UP_PERMISSION (PRINCIPAL_TYPE)
create index UPPERM_IDX__TARGET on UP_PERMISSION (TARGET)
create table UP_CACHE_BATCH (SERVER_ID nvarchar(36) not null, BATCH int not null, PART int not null, DATA varbinary(MAX) not null, primary key (SERVER_ID, BATCH, PART))
create table UP_CACHE_SERVER (SERVER_ID nvarchar(36) not null, LAST_BATCH int not null, HEARTBEAT int not null, primary key (SERVER_ID))
create table UP_ENTITY_CACHE_INVALIDATION (ENTITY_TYPE_ID int not null, ENTITY_KEY nvarchar(240) not null, INVALIDATION_TIME datetime2(6) not null, ENTITY_CACHE_ID int not null, primary key (ENTITY_TYPE_ID, ENTITY_KEY))
create table UP_ENTITY_LOCK (ENTITY_TYPE_ID int not null, ENTITY_KEY nvarchar(240) not null, LOCK_TYPE int not null, EXPIRATION_TIME datetime2(6) not null, LOCK_OWNER nvarchar(240) not null, primary key nonclustered (ENTITY_TYPE_ID, ENTITY_KEY, LOCK_OWNER, EXPIRATION_TIME))
create table UP_ENTITY_TYPE (ENTITY_TYPE_ID int not null, ENTITY_TYPE_NAME nvarchar(255), DESCRIPTIVE_NAME nvarchar(255), primary key (ENTITY_TYPE_ID))
create table UP_GROUP (GROUP_ID nvarchar(240) not null, CREATOR_ID nvarchar(240) not null, ENTITY_TYPE_ID int not null, GROUP_NAME nvarchar(255) not null, DESCRIPTION nvarchar(255), primary key (GROUP_ID))
create table UP_GROUP_MEMBERSHIP (GROUP_ID nvarchar(200) not null, MEMBER_SERVICE nvarchar(80) not null, MEMBER_KEY nvarchar(200) not null, MEMBER_IS_GROUP nvarchar(1) not null, primary key nonclustered (GROUP_ID, MEMBER_SERVICE, MEMBER_KEY, MEMBER_IS_GROUP))
create table UP_JGROUPS_SERVER (ADDRESS nvarchar(200) not null, NAME nvarchar(200), CLUSTER_NAME nvarchar(200) not null, IP nvarchar(200) not null, COORD bit, primary key (ADDRESS))
create table UP_LAYOUT_PARAM (USER_ID int not null, LAYOUT_ID int not null, STRUCT_ID int not null, STRUCT_PARM_NM nvarchar(35) not null, STRUCT_PARM_VAL nvarchar(2000) not null, primary key (USER_ID, LAYOUT_ID, STRUCT_ID, STRUCT_PARM_NM))
create table UP_LAYOUT_STRUCT (USER_ID int not null, LAYOUT_ID int not null, STRUCT_ID int not null, NEXT_STRUCT_ID int, CHLD_STRUCT_ID int, EXTERNAL_ID nvarchar(64), CHAN_ID int, NAME nvarchar(35), TYPE nvarchar(35), HIDDEN nvarchar(1), IMMUTABLE nvarchar(1), UNREMOVABLE nvarchar(1), primary key (LAYOUT_ID, USER_ID, STRUCT_ID))
create table UP_PERMISSION (OWNER nvarchar(255), PRINCIPAL_TYPE int, PRINCIPAL_KEY nvarchar(255), ACTIVITY nvarchar(255), TARGET nvarchar(255), PERMISSION_TYPE nvarchar(255), EFFECTIVE datetime2(6), EXPIRES datetime2(6))
create table UP_SEQUENCE (SEQUENCE_NAME nvarchar(255) not null, SEQUENCE_VALUE int, primary key (SEQUENCE_NAME))
create table UP_USER (USER_ID int not null, USER_NAME nvarchar(100), USER_DFLT_LAY_ID int, NEXT_STRUCT_ID int, LST_CHAN_UPDT_DT datetime2(6), primary key (USER_ID))
create table UP_USER_LAYOUT (LAYOUT_ID int not null, USER_ID int not null, LAYOUT_TITLE nvarchar(15), INIT_STRUCT_ID int, primary key (LAYOUT_ID, USER_ID))
create table UP_USER_LOCALE (USER_ID int not null, LOCALE nvarchar(64) not null, PRIORITY int, primary key (USER_ID, LOCALE))
create table UP_USER_PROFILE (USER_ID int not null, PROFILE_ID int not null, PROFILE_FNAME nvarchar(50) not null, PROFILE_NAME nvarchar(50), DESCRIPTION nvarchar(100), LAYOUT_ID int, STRUCTURE_SS_ID int, THEME_SS_ID int, primary key (USER_ID, PROFILE_ID))
-- tables.xml drop
drop table if exists UP_CACHE_BATCH
drop table if exists UP_CACHE_SERVER
drop table if exists UP_ENTITY_CACHE_INVALIDATION
drop table if exists UP_ENTITY_LOCK
drop table if exists UP_ENTITY_TYPE
drop table if exists UP_GROUP
drop table if exists UP_GROUP_MEMBERSHIP
drop table if exists UP_JGROUPS_SERVER
drop table if exists UP_LAYOUT_PARAM
drop table if exists UP_LAYOUT_STRUCT
drop table if exists UP_PERMISSION
drop table if exists UP_SEQUENCE
drop table if exists UP_USER
drop table if exists UP_USER_LAYOUT
drop table if exists UP_USER_LOCALE
drop table if exists UP_USER_PROFILE
