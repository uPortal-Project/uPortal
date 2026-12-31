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
package org.apereo.portal.adminpages.portletadministration;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;
import java.util.stream.Collectors;
import org.apereo.portal.portlet.om.PortletLifecycleState;
import org.apereo.portal.portlets.portletadmin.PortletDefinitionForm;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.Errors;

/** In a zone ahead of UTC, whose offset the stored format has no place for. */
public class PortletDetailsTest {

    private static final Instant NOW = Instant.parse("2030-01-01T12:00:00Z");

    private final TimeZone zone = TimeZone.getDefault();
    private final PortletDefinitionForm form = new PortletDefinitionForm();
    private PortletDetails stored;
    private PortletDetails details;

    @BeforeEach
    public void setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"));
        form.setTitle("News");
        form.setName("News");
        form.setFname("news");
        open();
    }

    @AfterEach
    public void tearDown() {
        TimeZone.setDefault(zone);
    }

    private void open() {
        stored = PortletDetails.of(form);
        details = PortletDetails.of(form);
    }

    private List<String> apply() {
        return apply(EnumSet.allOf(PortletLifecycleState.class));
    }

    private List<String> apply(Set<PortletLifecycleState> allowed) {
        final Errors errors = new BeanPropertyBindingResult(details, "details");
        details.applyTo(form, stored, allowed, NOW, errors);
        return errors.getFieldErrors().stream()
                .map(error -> error.getField() + " " + error.getCode())
                .collect(Collectors.toList());
    }

    @Test
    public void asksForTheNames() {
        details.setTitle(" ");
        details.setName("");
        details.setFname("");
        details.setTimeout("soon");
        assertEquals(
                List.of(
                        "title please.enter.title",
                        "name please.enter.name",
                        "fname please.enter.fname",
                        "timeout admin.portlet-administration.timeout.invalid"),
                apply());

        details.setTitle("\ud83d\ude00".repeat(128));
        details.setName("x".repeat(129));
        details.setFname("news/../admin");
        details.setTimeout(" 5000 ");
        assertEquals(List.of("name field.too.long", "fname fname.invalid"), apply());
    }

    @Test
    public void refusesAStateThatIsNotAllowed() {
        details.setState(PortletLifecycleState.PUBLISHED);
        assertEquals(
                List.of("state please.select.lifecycle.stage"),
                apply(EnumSet.of(PortletLifecycleState.CREATED)));
        assertEquals(PortletLifecycleState.CREATED, form.getLifecycleState());
        details.setState(null);
        assertEquals(List.of("state please.select.lifecycle.stage"), apply());
    }

    @Test
    public void plansThePublication() {
        details.setState(PortletLifecycleState.APPROVED);
        details.setPublishDate("2031-05-06");
        details.setPublishTime("12:30");
        assertEquals(List.of(), apply());
        assertEquals(
                Date.from(
                        LocalDateTime.of(2031, 5, 6, 12, 30)
                                .atZone(ZoneId.systemDefault())
                                .toInstant()),
                form.getPublishDateTime());
        assertEquals("12:30", PortletDetails.of(form).getPublishTime());

        // Only who may publish it can plan that
        assertEquals(List.of(), apply(EnumSet.of(PortletLifecycleState.APPROVED)));
        assertNull(form.getPublishDateTime());

        // The date counts for the state before it only, also when it is wrong
        details.setPublishDate("2029-05-06");
        assertEquals(List.of("publishDate auto.publish.date.must.be.future"), apply());
        details.setState(PortletLifecycleState.CREATED);
        assertEquals(List.of(), apply());
        assertNull(form.getPublishDateTime());
    }

    @Test
    public void plansTheExpiration() {
        details.setState(PortletLifecycleState.PUBLISHED);
        details.setExpirationTime("10:00");
        assertEquals(List.of("expirationDate admin.portlet-administration.date.invalid"), apply());
        details.setExpirationDate("2031-02-30");
        assertEquals(List.of("expirationDate admin.portlet-administration.date.invalid"), apply());
        details.setExpirationDate("2031-02-28");
        assertEquals(List.of(), apply());
        assertEquals("2031-02-28", PortletDetails.of(form).getExpirationDate());
        assertEquals("10:00", PortletDetails.of(form).getExpirationTime());
    }

    @Test
    public void plansThePublicationAndTheExpiration() {
        details.setState(PortletLifecycleState.APPROVED);
        details.setPublishDate("2031-05-06");
        details.setExpirationDate("2031-05-06");
        assertEquals(
                List.of("expirationDate admin.portlet-administration.expire.after.publish"),
                apply());
        details.setExpirationDate("2031-06-07");
        assertEquals(List.of(), apply());
        assertEquals("2031-05-06", PortletDetails.of(form).getPublishDate());
        assertEquals("2031-06-07", PortletDetails.of(form).getExpirationDate());
    }

    @Test
    public void storesTheMaintenanceInUtcAndShowsItInTheZoneOfTheServer() {
        details.setState(PortletLifecycleState.MAINTENANCE);
        details.setMaintenanceMessage("Back soon");
        details.setStopDate("2031-05-06");
        details.setStopTime("03:00");
        details.setRestartDate("2031-05-06");
        details.setRestartTime("09:15");
        assertEquals(List.of(), apply());

        assertFalse(form.getStopImmediately());
        assertEquals("5/5/2031 21:30", form.getStopDate() + " " + form.getStopTime());
        assertEquals("5/6/2031 03:45", form.getRestartDate() + " " + form.getRestartTime());
        assertEquals("0", form.getTimezoneOffsetInHours());
        assertEquals("Back soon", form.getCustomMaintenanceMessage());
        final PortletDetails shown = PortletDetails.of(form);
        assertEquals("2031-05-06 03:00", shown.getStopDate() + " " + shown.getStopTime());
        assertEquals("2031-05-06 09:15", shown.getRestartDate() + " " + shown.getRestartTime());

        details.setRestartTime("02:59");
        assertEquals(
                List.of(
                        "restartDate"
                                + " maintenance.scheduler.restart.date.must.be.after.stop.date"),
                apply());
    }

    @Test
    public void readsAMaintenanceThatTheOldFormStored() {
        // 22:00 in New York in summer, whose browser sent 4
        form.setStopDate("7/4/2031");
        form.setStopTime("22:00");
        form.setTimezoneOffsetInHours("4");
        assertEquals("2031-07-05", PortletDetails.of(form).getStopDate());
        assertEquals("07:30", PortletDetails.of(form).getStopTime());

        // Berlin, which the scheduler couldn't read
        form.setTimezoneOffsetInHours("-2");
        assertEquals("01:30", PortletDetails.of(form).getStopTime());
        form.setStopDate("soon");
        assertEquals("", PortletDetails.of(form).getStopDate());
    }

    @Test
    public void keepsThePlannedMaintenanceOfAPublishedPortlet() {
        form.setLifecycleState(PortletLifecycleState.PUBLISHED);
        form.setStopDate("5/5/2031");
        form.setStopTime("21:30");
        open();
        assertEquals(List.of(), apply());
        assertEquals("5/5/2031 21:30", form.getStopDate() + " " + form.getStopTime());
        assertTrue(form.getRestartManually());

        // Also when the user tried another state first
        details.setState(PortletLifecycleState.APPROVED);
        details.setTitle("");
        assertEquals(List.of("title please.enter.title"), apply());
        details.setState(PortletLifecycleState.PUBLISHED);
        details.setTitle("News");
        assertEquals(List.of(), apply());
        assertEquals("5/5/2031 21:30", form.getStopDate() + " " + form.getStopTime());

        details.setCancelMaintenance(true);
        assertEquals(List.of(), apply());
        assertNull(form.getStopDate());
        assertTrue(form.getStopImmediately());
    }

    @Test
    public void endsTheMaintenanceWithTheState() {
        form.setLifecycleState(PortletLifecycleState.MAINTENANCE);
        form.setRestartDate("5/5/2031");
        form.setRestartTime("21:30");
        open();
        details.setState(PortletLifecycleState.PUBLISHED);

        assertEquals(List.of(), apply());

        assertNull(form.getRestartDate());
        assertTrue(form.getRestartManually());
    }
}
