/**
 * Licensed to Apereo under one or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information regarding copyright ownership. Apereo
 * licenses this file to you under the Apache License, Version 2.0 (the "License"); you may not use
 * this file except in compliance with the License. You may obtain a copy of the License at the
 * following location:
 *
 * <p>http://www.apache.org/licenses/LICENSE-2.0
 *
 * <p>Unless required by applicable law or agreed to in writing, software distributed under the
 * License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
 * express or implied. See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apereo.portal.groups.filesystem;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.groups.GroupServiceConfiguration;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupConstants.SearchMethod;
import org.apereo.portal.groups.IGroupMember;
import org.apereo.portal.security.IPerson;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests the file-reading behavior a site relies on when it points the file system group service at
 * a directory of group files: which members a group file lists, how entity members and group
 * members are told apart, how a group that contains other groups is read, how a group is found by
 * name, and how the store behaves when a file changes, is removed, or is never there.
 *
 * <p>These tests drive the store through the methods that read the file system and return keys,
 * ids, files and {@link EntityIdentifier}s. They do not call the methods that build an {@link
 * IEntityGroup} or {@link org.apereo.portal.groups.IEntity} object ({@code find} on an existing
 * group, {@code findEntitiesForGroup}), because those build model objects that need the portal
 * application context and the entity-type registry. The one check through the group service covers
 * that path.
 *
 * <p>The store is exercised with the node separator the shipped configuration uses, a period, so a
 * period in a relative path is held in the key as a dollar sign and turned back on the way out.
 */
public class FileSystemGroupStoreTest {

    // The entity-type sub-directory a groups root holds for person groups.
    private static final String IPERSON_TYPE = IPerson.class.getName();

    @TempDir public File tempFolder;

    private FileSystemGroupStore store;
    private File root;
    private File typeDir;

    @BeforeEach
    public void setUp() throws Exception {
        // A configuration with no node separator attribute uses the shipped default, a period.
        GroupServiceConfiguration config = new GroupServiceConfiguration();
        store = new FileSystemGroupStore(config);

        root = tempFolder;
        store.setGroupsRootPath(root.getAbsolutePath());

        typeDir = new File(root, IPERSON_TYPE);
        assertTrue(typeDir.mkdirs());

        // A group held in a file: two person members, one group member named by key, with a
        // comment line and a blank line that are both ignored.
        writeLines(
                new File(typeDir, "staff"),
                "# the staff group",
                "student",
                "admin",
                "group:" + keyFor(new File(typeDir, "faculty")),
                "",
                "# trailing comment");

        writeLines(new File(typeDir, "faculty"), "teacher", "dean");

        // A group that contains other groups, held as a directory of group files.
        File departments = new File(typeDir, "departments");
        assertTrue(departments.mkdirs());
        writeLines(new File(departments, "science"), "curie");
        writeLines(new File(departments, "humanities"), "austen");

        // A group whose name starts with an upper-case letter, for the case tests.
        writeLines(new File(typeDir, "Athletics"), "jordan");

        // Files the file filter hides from a recursive scan.
        writeLines(new File(typeDir, "README.txt"), "not a group");
        writeLines(new File(typeDir, "#editor-backup"), "not a group");
    }

    private void writeLines(File file, String... lines) throws Exception {
        Files.write(file.toPath(), Arrays.asList(lines), UTF_8);
    }

    private String keyFor(File file) {
        return store.getKeyFromFile(file);
    }

    private static Set<String> setOf(String... values) {
        return new HashSet<>(Arrays.asList(values));
    }

    private static Set<String> keysOf(EntityIdentifier[] ids) {
        Set<String> keys = new HashSet<>();
        for (EntityIdentifier id : ids) {
            keys.add(id.getKey());
        }
        return keys;
    }

    private IEntityGroup groupWithKey(File file) {
        IEntityGroup group = mock(IEntityGroup.class);
        when(group.getLocalKey()).thenReturn(keyFor(file));
        return group;
    }

    // People in a file: entity members are read, comments and blank lines are skipped, and a
    // group: line is not counted as a person.
    @Test
    public void readsPersonMembersFromAGroupFile() throws Exception {
        Collection<String> ids = store.getEntityIdsFromFile(new File(typeDir, "staff"));
        assertEquals(setOf("student", "admin"), new HashSet<>(ids));
    }

    // The same file: only the group: line is read as a group member.
    @Test
    public void readsGroupMembersFromAGroupFile() throws Exception {
        Collection<String> ids = store.getGroupIdsFromFile(new File(typeDir, "staff"));
        assertEquals(setOf(keyFor(new File(typeDir, "faculty"))), new HashSet<>(ids));
    }

    // A group held in a file reports its group members by key.
    @Test
    public void findsMemberGroupKeysOfAFileGroup() {
        IEntityGroup staff = groupWithKey(new File(typeDir, "staff"));
        String[] keys = store.findMemberGroupKeys(staff);
        assertEquals(setOf(keyFor(new File(typeDir, "faculty"))), setOf(keys));
    }

    // A group that contains other groups, held as a directory, reports each child group by key.
    @Test
    public void findsMemberGroupKeysOfADirectoryGroup() {
        IEntityGroup departments = groupWithKey(new File(typeDir, "departments"));
        String[] keys = store.findMemberGroupKeys(departments);
        assertEquals(
                setOf(
                        keyFor(new File(typeDir, "departments/science")),
                        keyFor(new File(typeDir, "departments/humanities"))),
                setOf(keys));
    }

    // Membership of a file group: a listed person is a member, an unlisted one is not, and the
    // named group member is a member.
    @Test
    public void fileGroupContainsItsPersonAndGroupMembers() {
        IEntityGroup staff = groupWithKey(new File(typeDir, "staff"));

        IGroupMember student = mock(IGroupMember.class);
        when(student.isGroup()).thenReturn(false);
        when(student.getKey()).thenReturn("student");
        assertTrue(store.contains(staff, student));

        IGroupMember guest = mock(IGroupMember.class);
        when(guest.isGroup()).thenReturn(false);
        when(guest.getKey()).thenReturn("guest");
        assertFalse(store.contains(staff, guest));

        IGroupMember faculty = mock(IGroupMember.class);
        when(faculty.isGroup()).thenReturn(true);
        when(faculty.getKey()).thenReturn(keyFor(new File(typeDir, "faculty")));
        assertTrue(store.contains(staff, faculty));
    }

    // Membership of a directory group: a child group file is a member, an unrelated group is not.
    @Test
    public void directoryGroupContainsItsChildGroups() {
        IEntityGroup departments = groupWithKey(new File(typeDir, "departments"));

        IEntityGroup science = groupWithKey(new File(typeDir, "departments/science"));
        when(science.isGroup()).thenReturn(true);
        assertTrue(store.contains(departments, science));

        IEntityGroup staff = groupWithKey(new File(typeDir, "staff"));
        when(staff.isGroup()).thenReturn(true);
        assertFalse(store.contains(departments, staff));
    }

    // Search by name: starts-with finds every group whose file or directory name starts with the
    // query, anywhere under the type root.
    @Test
    public void searchFindsGroupsByStartOfName() {
        EntityIdentifier[] ids =
                store.searchForGroups("s", SearchMethod.STARTS_WITH, IPerson.class);
        assertEquals(
                setOf(
                        keyFor(new File(typeDir, "staff")),
                        keyFor(new File(typeDir, "departments/science"))),
                keysOf(ids));
    }

    // Search by name: a discrete query matches one name exactly, and a contains query matches a
    // directory group by part of its name.
    @Test
    public void searchFindsGroupsByExactAndPartialName() {
        EntityIdentifier[] exact =
                store.searchForGroups("faculty", SearchMethod.DISCRETE, IPerson.class);
        assertEquals(setOf(keyFor(new File(typeDir, "faculty"))), keysOf(exact));

        EntityIdentifier[] partial =
                store.searchForGroups("epart", SearchMethod.CONTAINS, IPerson.class);
        assertEquals(setOf(keyFor(new File(typeDir, "departments"))), keysOf(partial));
    }

    // Names in another case: the case insensitive methods ignore case, while the case sensitive
    // methods still match case exactly.
    @Test
    public void searchIsCaseInsensitiveForTheCaseInsensitiveMethods() {
        EntityIdentifier[] caseInsensitive =
                store.searchForGroups("athletics", SearchMethod.DISCRETE_CI, IPerson.class);
        assertEquals(setOf(keyFor(new File(typeDir, "Athletics"))), keysOf(caseInsensitive));

        EntityIdentifier[] wrongCase =
                store.searchForGroups("athletics", SearchMethod.DISCRETE, IPerson.class);
        assertEquals(0, wrongCase.length);

        EntityIdentifier[] sameCase =
                store.searchForGroups("Athletics", SearchMethod.DISCRETE, IPerson.class);
        assertEquals(setOf(keyFor(new File(typeDir, "Athletics"))), keysOf(sameCase));
    }

    // The query is matched as plain text, not a regular expression: a name with a regex character
    // matches only itself. A period matches a period, not any character, and a plus sign does not
    // throw or act as a quantifier.
    @Test
    public void searchMatchesTheQueryLiterally() throws Exception {
        writeLines(new File(typeDir, "a.b"), "someone");
        writeLines(new File(typeDir, "axb"), "someone");
        writeLines(new File(typeDir, "c++"), "someone");

        EntityIdentifier[] period =
                store.searchForGroups("a.b", SearchMethod.DISCRETE, IPerson.class);
        assertEquals(setOf(keyFor(new File(typeDir, "a.b"))), keysOf(period));

        EntityIdentifier[] plus =
                store.searchForGroups("c++", SearchMethod.CONTAINS, IPerson.class);
        assertEquals(setOf(keyFor(new File(typeDir, "c++"))), keysOf(plus));
    }

    // A changed file is read again: the id readers do not cache, so a member added to a file is
    // seen on the next read.
    @Test
    public void readsAChangedFileAgain() throws Exception {
        File staff = new File(typeDir, "staff");
        assertEquals(setOf("student", "admin"), new HashSet<>(store.getEntityIdsFromFile(staff)));

        writeLines(staff, "student", "admin", "guest");

        assertEquals(
                setOf("student", "admin", "guest"),
                new HashSet<>(store.getEntityIdsFromFile(staff)));
    }

    // A removed file: find returns null rather than throwing.
    @Test
    public void findReturnsNullForARemovedFile() {
        File staff = new File(typeDir, "staff");
        String key = keyFor(staff);
        assertTrue(staff.delete());
        assertNull(store.find(key));
    }

    // A key that names nothing on disk: find returns null.
    @Test
    public void findReturnsNullForAKeyThatNamesNothing() {
        assertNull(store.find(keyFor(new File(typeDir, "does-not-exist"))));
    }

    // A missing groups root: the type root is null, search returns nothing, and find returns null,
    // none of them throwing.
    @Test
    public void handlesAMissingRoot() {
        GroupServiceConfiguration config = new GroupServiceConfiguration();
        FileSystemGroupStore empty = new FileSystemGroupStore(config);
        empty.setGroupsRootPath(new File(tempFolder, "not-there").getAbsolutePath());

        assertNull(empty.getFileRoot(IPerson.class));
        assertEquals(0, empty.searchForGroups("s", SearchMethod.STARTS_WITH, IPerson.class).length);
        assertNull(empty.find(IPERSON_TYPE.replace('.', '$') + "/staff"));
    }

    // The bad separator for this platform is turned into the good one when a key becomes a path.
    @Test
    public void conformsTheSeparatorInAPath() {
        char good = File.separatorChar;
        char bad = (good == '/') ? '\\' : '/';
        String key = "a" + bad + "b";
        String path = store.getFilePathFromKey(key);
        assertTrue(path.indexOf(bad) < 0);
        assertTrue(path.endsWith("a" + good + "b"));
    }

    // A name with a space and a period round-trips: the period is held as a dollar sign in the key
    // and turned back into a period in the path, so the file is found again.
    @Test
    public void roundTripsANameWithASpaceAndPeriod() throws Exception {
        File file = new File(typeDir, "it. support");
        writeLines(file, "someone");

        String key = keyFor(file);
        File back = new File(store.getFilePathFromKey(key));
        assertTrue(back.exists());
        assertEquals(file.getAbsolutePath(), back.getAbsolutePath());
    }

    // A name that already holds a dollar sign cannot round-trip under the period separator: the key
    // reader does not distinguish it from a substituted period, so the path reader turns it into a
    // period and the file is not found. This records the limit of the shipped separator.
    @Test
    public void cannotRoundTripANameWithADollarSignUnderThePeriodSeparator() throws Exception {
        File file = new File(typeDir, "r$d");
        writeLines(file, "someone");

        String key = keyFor(file);
        File back = new File(store.getFilePathFromKey(key));
        assertFalse(back.exists());
    }
}
