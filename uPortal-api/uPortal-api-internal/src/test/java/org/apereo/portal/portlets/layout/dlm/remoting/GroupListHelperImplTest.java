package org.apereo.portal.portlets.layout.dlm.remoting;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import javax.naming.Name;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.IBasicEntity;
import org.apereo.portal.InvalidInputException;
import org.apereo.portal.groups.GroupsException;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IEntityNameFinder;
import org.apereo.portal.groups.IGroupMember;
import org.apereo.portal.groups.IIndividualGroupService;
import org.apereo.portal.layout.dlm.remoting.GroupListHelperImpl;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.services.AuthorizationServiceFacade;
import org.apereo.portal.services.EntityNameFinderService;
import org.apereo.portal.services.GroupService;
import org.apereo.portal.utils.ReadAhead;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.MockitoAnnotations;

public class GroupListHelperImplTest {

    @Mock private IEntityGroup entityGroup;

    @Mock private IGroupMember groupMember;

    @BeforeEach
    public void setup() throws Exception {
        entityGroup = Mockito.mock(IEntityGroup.class);
        groupMember = Mockito.mock(IGroupMember.class);
        MockitoAnnotations.initMocks(this);
    }

    /** The sources of people can then read them together. */
    @Test
    public void saysWhichMembersItIsGoingToAskFor() throws Exception {
        final IGroupMember ann = Mockito.mock(IGroupMember.class);
        final IGroupMember bob = Mockito.mock(IGroupMember.class);
        Mockito.when(ann.getKey()).thenReturn("ann");
        Mockito.when(bob.getKey()).thenReturn("bob");
        Mockito.doReturn(IPerson.class).when(ann).getLeafType();
        Mockito.doReturn(IPerson.class).when(bob).getLeafType();
        final IEntityGroup group = Mockito.mock(IEntityGroup.class);
        Mockito.when(group.getChildren()).thenReturn(Set.of(ann, bob));
        final List<Boolean> covered = new ArrayList<>();
        final IEntityNameFinder names = Mockito.mock(IEntityNameFinder.class);
        Mockito.when(names.getName(Mockito.any()))
                .thenAnswer(
                        call -> {
                            covered.add(ReadAhead.covers("ann") && ReadAhead.covers("bob"));
                            return "Name";
                        });
        final EntityNameFinderService finders = Mockito.mock(EntityNameFinderService.class);
        Mockito.when(finders.getNameFinder(IPerson.class)).thenReturn(names);
        try (MockedStatic<GroupService> groups = Mockito.mockStatic(GroupService.class);
                MockedStatic<EntityNameFinderService> service =
                        Mockito.mockStatic(EntityNameFinderService.class);
                MockedStatic<AuthorizationServiceFacade> authorization =
                        Mockito.mockStatic(AuthorizationServiceFacade.class)) {
            groups.when(() -> GroupService.findGroup("local.1")).thenReturn(group);
            service.when(EntityNameFinderService::instance).thenReturn(finders);
            authorization
                    .when(AuthorizationServiceFacade::instance)
                    .thenReturn(
                            Mockito.mock(
                                    AuthorizationServiceFacade.class, Mockito.RETURNS_DEEP_STUBS));

            new GroupListHelperImpl().getEntity("group", "local.1", true);
        }
        assertEquals(List.of(true, true), covered);
    }

    @Test
    public void testGetEntityTypesForGroupTypeGroup() {
        GroupListHelperImpl helper = new GroupListHelperImpl();
        Set<String> res = helper.getEntityTypesForGroupType(EntityEnum.GROUP.name());
        assertEquals(2, res.size());
        assertTrue(res.contains(EntityEnum.GROUP.name()));
        assertTrue(res.contains(EntityEnum.PERSON.toString()));
    }

    @Test
    public void testGetEntityTypesForGroupTypeCategory() {
        GroupListHelperImpl helper = new GroupListHelperImpl();
        Set<String> res = helper.getEntityTypesForGroupType(EntityEnum.CATEGORY.name());
        assertEquals(2, res.size());
        assertTrue(res.contains(EntityEnum.CATEGORY.name()));
        assertTrue(res.contains(EntityEnum.PORTLET.toString()));
    }

    @Test
    public void testGetEntityTypesForGroupTypePerson() {
        GroupListHelperImpl helper = new GroupListHelperImpl();
        assertThrows(
                IllegalArgumentException.class,
                () -> helper.getEntityTypesForGroupType(EntityEnum.PERSON.name()));
    }

    @Test
    public void testGetEntityTypesForGroupTypePortlet() {
        GroupListHelperImpl helper = new GroupListHelperImpl();
        assertThrows(
                IllegalArgumentException.class,
                () -> helper.getEntityTypesForGroupType(EntityEnum.PORTLET.name()));
    }

    @Test
    public void testGetEntityForPrincipalNull() {
        GroupListHelperImpl helper = new GroupListHelperImpl();
        assertThrows(IllegalArgumentException.class, () -> helper.getEntityForPrincipal(null));
    }

    @Test
    public void testGetEntityForPrincipalUnreadable() {
        GroupListHelperImpl helper = new GroupListHelperImpl();
        for (String principal :
                new String[] {"", "ALL", "student", "x.student", "2.", "99999999999.x"}) {
            Assertions.assertNull(helper.getEntityForPrincipal(principal), principal);
        }
    }

    @Test
    public void testGetEntityOfAnUnknownType() {
        assertThrows(
                InvalidInputException.class,
                () -> new GroupListHelperImpl().getEntity("unknown", "x", false));
    }

    @Test
    public void testSearchForAnUnknownType() {
        assertThrows(
                InvalidInputException.class,
                () -> new GroupListHelperImpl().search("unknown", "x"));
    }

    @Test
    public void testGetPrincipalForEntityNull() {
        GroupListHelperImpl helper = new GroupListHelperImpl();
        assertThrows(IllegalArgumentException.class, () -> helper.getPrincipalForEntity(null));
    }

    @Test
    public void testSearchEntityNull() {
        GroupListHelperImpl helper = new GroupListHelperImpl();
        assertThrows(IllegalArgumentException.class, () -> helper.search(null, "asdf"));
    }

    @Test
    public void testGetEntityNull() {
        GroupListHelperImpl helper = new GroupListHelperImpl();
        assertThrows(IllegalArgumentException.class, () -> helper.getEntity(null, "asdf", true));
    }

    @Test
    public void testGetEntityTypeNull() {
        GroupListHelperImpl helper = new GroupListHelperImpl();
        assertThrows(IllegalArgumentException.class, () -> helper.getEntityType(null));
    }

    @Test
    public void testGetEntityTypePortlet() {
        GroupListHelperImpl helper = new GroupListHelperImpl();
        IGroupMember mocked = manuallyMockGroupMember(IPortletDefinition.class);

        EntityEnum ee = helper.getEntityType(mocked);
        assertEquals("portlet", ee.toString());
    }

    @Test
    public void testGetEntityTypeCategory() {
        GroupListHelperImpl helper = new GroupListHelperImpl();
        MockedGroupMemberEntityGroup mocked =
                new MockedGroupMemberEntityGroup(IPortletDefinition.class);

        EntityEnum ee = helper.getEntityType(mocked);
        assertEquals("category", ee.toString());
    }

    @Test
    public void testGetPrincipalForEntityTypeIsNull() {
        GroupListHelperImpl helper = new GroupListHelperImpl();

        Mockito.when(entityGroup.getKey()).thenReturn("test-key");
        Mockito.when(entityGroup.getName()).thenReturn("test-name");
        Mockito.when(entityGroup.getCreatorID()).thenReturn("test-cid");
        Mockito.when(entityGroup.getDescription()).thenReturn("test-desc");

        JsonEntityBean jeb = new JsonEntityBean(entityGroup, EntityEnum.PORTLET);
        EntityEnum ee = null;
        jeb.setEntityType(ee);
        assertThrows(IllegalArgumentException.class, () -> helper.getPrincipalForEntity(jeb));
    }

    @Test
    public void testLookupEntityNameNull() {
        GroupListHelperImpl helper = new GroupListHelperImpl();
        assertThrows(IllegalArgumentException.class, () -> helper.lookupEntityName(null));
    }

    @Test
    public void testLookupEntityNameTypeIsNull() {
        GroupListHelperImpl helper = new GroupListHelperImpl();

        Mockito.when(entityGroup.getKey()).thenReturn("test-key");
        Mockito.when(entityGroup.getName()).thenReturn("test-name");
        Mockito.when(entityGroup.getCreatorID()).thenReturn("test-cid");
        Mockito.when(entityGroup.getDescription()).thenReturn("test-desc");

        JsonEntityBean jeb = new JsonEntityBean(entityGroup, EntityEnum.PORTLET);
        EntityEnum ee = null;
        jeb.setEntityType(ee);
        assertThrows(IllegalArgumentException.class, () -> helper.lookupEntityName(jeb));
    }

    @Test
    public void testPopulateChildrenBeanNull() {
        GroupListHelperImpl helper = new GroupListHelperImpl();
        assertThrows(IllegalArgumentException.class, () -> helper.lookupEntityName(null));
    }

    @Test
    public void testGetEntityByGroupMemberNull() {
        GroupListHelperImpl helper = new GroupListHelperImpl();
        assertThrows(IllegalArgumentException.class, () -> helper.getEntity(null));
    }

    @Test
    public void testGetEntityBeansNull() {
        GroupListHelperImpl helper = new GroupListHelperImpl();

        assertEquals(Collections.EMPTY_LIST, helper.getEntityBeans(null));
    }

    @Test
    public void testGetEntityBeansEmpty() {
        GroupListHelperImpl helper = new GroupListHelperImpl();

        assertEquals(Collections.EMPTY_LIST, helper.getEntityBeans(new ArrayList<String>()));
    }

    private IGroupMember manuallyMockGroupMember(Class<? extends IBasicEntity> leafType) {
        return new IGroupMember() {
            @Override
            public Set<IEntityGroup> getAncestorGroups() throws GroupsException {
                return null;
            }

            @Override
            public Set<IEntityGroup> getParentGroups() throws GroupsException {
                return null;
            }

            @Override
            public String getKey() {
                return null;
            }

            @Override
            public Class<? extends IBasicEntity> getLeafType() {
                return leafType;
            }

            @Override
            public Class getType() {
                return null;
            }

            @Override
            public EntityIdentifier getUnderlyingEntityIdentifier() {
                return null;
            }

            @Override
            public boolean isDeepMemberOf(IEntityGroup group) throws GroupsException {
                return false;
            }

            @Override
            public boolean isGroup() {
                return false;
            }

            @Override
            public boolean isMemberOf(IEntityGroup group) throws GroupsException {
                return false;
            }

            @Override
            public IEntityGroup asGroup() {
                return null;
            }

            @Override
            public EntityIdentifier getEntityIdentifier() {
                return null;
            }
        };
    }

    private static final class MockedGroupMemberEntityGroup implements IGroupMember, IEntityGroup {
        private Class<? extends IBasicEntity> leafType;

        public MockedGroupMemberEntityGroup(Class<? extends IBasicEntity> leafType) {
            this.leafType = leafType;
        }

        @Override
        public boolean hasMembers() throws GroupsException {
            return false;
        }

        @Override
        public boolean contains(IGroupMember gm) throws GroupsException {
            return false;
        }

        @Override
        public boolean deepContains(IGroupMember gm) throws GroupsException {
            return false;
        }

        @Override
        public Set<IGroupMember> getChildren() throws GroupsException {
            return null;
        }

        @Override
        public Set<IGroupMember> getDescendants() throws GroupsException {
            return null;
        }

        @Override
        public void addChild(IGroupMember gm) throws GroupsException {}

        @Override
        public void delete() throws GroupsException {}

        @Override
        public String getCreatorID() {
            return null;
        }

        @Override
        public String getDescription() {
            return null;
        }

        @Override
        public String getLocalKey() {
            return null;
        }

        @Override
        public String getName() {
            return null;
        }

        @Override
        public Name getServiceName() {
            return null;
        }

        @Override
        public boolean isEditable() throws GroupsException {
            return false;
        }

        @Override
        public void removeChild(IGroupMember gm) throws GroupsException {}

        @Override
        public void setCreatorID(String userID) {}

        @Override
        public void setDescription(String name) {}

        @Override
        public void setName(String name) throws GroupsException {}

        @Override
        public void update() throws GroupsException {}

        @Override
        public void updateMembers() throws GroupsException {}

        @Override
        public void setLocalGroupService(IIndividualGroupService groupService)
                throws GroupsException {}

        @Override
        public Set<IEntityGroup> getAncestorGroups() throws GroupsException {
            return null;
        }

        @Override
        public Set<IEntityGroup> getParentGroups() throws GroupsException {
            return null;
        }

        @Override
        public String getKey() {
            return null;
        }

        @Override
        public Class<? extends IBasicEntity> getLeafType() {
            return leafType;
        }

        @Override
        public Class getType() {
            return null;
        }

        @Override
        public EntityIdentifier getUnderlyingEntityIdentifier() {
            return null;
        }

        @Override
        public boolean isDeepMemberOf(IEntityGroup group) throws GroupsException {
            return false;
        }

        @Override
        public boolean isGroup() {
            return false;
        }

        @Override
        public boolean isMemberOf(IEntityGroup group) throws GroupsException {
            return false;
        }

        @Override
        public IEntityGroup asGroup() {
            return null;
        }

        @Override
        public EntityIdentifier getEntityIdentifier() {
            return null;
        }
    }
}
