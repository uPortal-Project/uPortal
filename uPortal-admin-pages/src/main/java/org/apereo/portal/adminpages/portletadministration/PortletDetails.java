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

import java.io.Serializable;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Date;
import java.util.Set;
import org.apereo.portal.dao.usertype.FunctionalNameType;
import org.apereo.portal.portlet.om.PortletLifecycleState;
import org.apereo.portal.portlets.portletadmin.PortletDefinitionForm;
import org.jspecify.annotations.Nullable;
import org.springframework.validation.Errors;

/**
 * The fields of the form that every portlet has, as the user entered them. {@link #applyTo} checks
 * them and puts them into the {@link PortletDefinitionForm} that is saved.
 *
 * <p>Dates and times are in the time zone of the portal's server, and are sent as {@code
 * 2031-05-06} and {@code 14:30} by the browser's date and time fields.
 */
public class PortletDetails implements Serializable {

    private static final long serialVersionUID = 1L;

    /* The sizes of the columns of UP_PORTLET_DEF and UP_PORTLET_DEF_PARAM */
    private static final int MAX_TITLE = 128;
    private static final int MAX_NAME = 128;
    private static final int MAX_FNAME = 255;
    private static final int MAX_DESCRIPTION = 255;
    static final int MAX_PARAMETER = 2000;

    /** What PortletAdministrationHelper and PortletMaintenanceScheduler read. */
    private static final DateTimeFormatter STORED_DATE = DateTimeFormatter.ofPattern("M/d/yyyy");

    private static final DateTimeFormatter STORED_TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter STORED = DateTimeFormatter.ofPattern("M/d/yyyy H:mm");

    private String title = "";
    private String name = "";
    private String fname = "";
    private String description = "";
    private String timeout = "";
    private String publishDate = "";
    private String publishTime = "";
    private String expirationDate = "";
    private String expirationTime = "";
    private String maintenanceMessage = "";
    private String stopDate = "";
    private String stopTime = "";
    private String restartDate = "";
    private String restartTime = "";
    private boolean editable;
    private boolean configurable;
    private boolean hasHelp;
    private boolean hasAbout;
    private boolean cancelMaintenance;
    private @Nullable PortletLifecycleState state;

    static PortletDetails of(PortletDefinitionForm form) {
        final PortletDetails details = new PortletDetails();
        details.title = nullToEmpty(form.getTitle());
        details.name = nullToEmpty(form.getName());
        details.fname = nullToEmpty(form.getFname());
        details.description = nullToEmpty(form.getDescription());
        details.timeout = Integer.toString(form.getTimeout());
        details.editable = form.isEditable();
        details.configurable = form.isConfigurable();
        details.hasHelp = form.isHasHelp();
        details.hasAbout = form.isHasAbout();
        details.state = form.getLifecycleState();
        details.maintenanceMessage = nullToEmpty(form.getCustomMaintenanceMessage());

        final LocalDateTime publish = toLocal(form.getPublishDateTime());
        details.publishDate = dateOf(publish);
        details.publishTime = timeOf(publish);
        final LocalDateTime expiration = toLocal(form.getExpirationDateTime());
        details.expirationDate = dateOf(expiration);
        details.expirationTime = timeOf(expiration);
        final String offset = form.getTimezoneOffsetInHours();
        final LocalDateTime stop = readStored(form.getStopDate(), form.getStopTime(), offset);
        details.stopDate = dateOf(stop);
        details.stopTime = timeOf(stop);
        final LocalDateTime restart =
                readStored(form.getRestartDate(), form.getRestartTime(), offset);
        details.restartDate = dateOf(restart);
        details.restartTime = timeOf(restart);
        return details;
    }

    /**
     * Puts the fields into the form, or rejects them.
     *
     * @param stored the fields as they were when the user opened the form
     * @param allowed the states that the user may give the portlet
     * @param now the time that planned dates have to be after
     */
    void applyTo(
            PortletDefinitionForm form,
            PortletDetails stored,
            Set<PortletLifecycleState> allowed,
            Instant now,
            Errors errors) {
        applyBasics(form, errors);
        final PortletLifecycleState chosen = state;
        if (chosen == null || !allowed.contains(chosen)) {
            errors.rejectValue("state", "please.select.lifecycle.stage");
            return;
        }
        form.setLifecycleState(chosen);
        applyPlannedStates(form, chosen, allowed, now, errors);
        if (chosen == PortletLifecycleState.MAINTENANCE) {
            applyMaintenance(form, now, errors);
        } else {
            // A published portlet keeps its planned maintenance, unless the user cancels it
            final boolean kept =
                    chosen == PortletLifecycleState.PUBLISHED
                            && stored.isMaintenancePlanned()
                            && !cancelMaintenance;
            final ZonedDateTime stop =
                    kept ? read("stopDate", stored.stopDate, stored.stopTime, errors) : null;
            setMaintenance(
                    form,
                    stop,
                    stop != null
                            ? read("restartDate", stored.restartDate, stored.restartTime, errors)
                            : null);
        }
    }

    /** Whether the portlet is published until its maintenance starts. */
    boolean isMaintenancePlanned() {
        return state == PortletLifecycleState.PUBLISHED && !stopDate.isEmpty();
    }

    private void applyBasics(PortletDefinitionForm form, Errors errors) {
        checkText("title", title, MAX_TITLE, "please.enter.title", errors);
        checkText("name", name, MAX_NAME, "please.enter.name", errors);
        checkText("fname", fname, MAX_FNAME, "please.enter.fname", errors);
        if (!fname.isBlank() && !FunctionalNameType.isValid(fname)) {
            errors.rejectValue("fname", "fname.invalid");
        }
        checkLength("description", description, MAX_DESCRIPTION, errors);
        form.setTitle(title);
        form.setName(name);
        form.setFname(fname);
        form.setDescription(description);
        try {
            form.setTimeout(Integer.parseInt(timeout.trim()));
        } catch (NumberFormatException e) {
            errors.rejectValue("timeout", "admin.portlet-administration.timeout.invalid");
        }
        form.setEditable(editable);
        form.setConfigurable(configurable);
        form.setHasHelp(hasHelp);
        form.setHasAbout(hasAbout);
    }

    /** A planned date counts for the states that come before it. */
    private void applyPlannedStates(
            PortletDefinitionForm form,
            PortletLifecycleState chosen,
            Set<PortletLifecycleState> allowed,
            Instant now,
            Errors errors) {
        ZonedDateTime publish = null;
        if (chosen == PortletLifecycleState.APPROVED
                && allowed.contains(PortletLifecycleState.PUBLISHED)) {
            publish = read("publishDate", publishDate, publishTime, errors);
            checkFuture("publishDate", publish, now, "auto.publish.date.must.be.future", errors);
        }
        form.setPublishDateTime(publish != null ? Date.from(publish.toInstant()) : null);

        ZonedDateTime expiration = null;
        if ((chosen == PortletLifecycleState.APPROVED || chosen == PortletLifecycleState.PUBLISHED)
                && allowed.contains(PortletLifecycleState.EXPIRED)) {
            expiration = read("expirationDate", expirationDate, expirationTime, errors);
            checkFuture(
                    "expirationDate", expiration, now, "auto.expire.date.must.be.future", errors);
            if (publish != null && expiration != null && !expiration.isAfter(publish)) {
                errors.rejectValue(
                        "expirationDate", "admin.portlet-administration.expire.after.publish");
            }
        }
        form.setExpirationDateTime(expiration != null ? Date.from(expiration.toInstant()) : null);
    }

    private void applyMaintenance(PortletDefinitionForm form, Instant now, Errors errors) {
        checkLength("maintenanceMessage", maintenanceMessage, MAX_PARAMETER, errors);
        form.setCustomMaintenanceMessage(maintenanceMessage);
        final ZonedDateTime stop = read("stopDate", stopDate, stopTime, errors);
        checkFuture(
                "stopDate", stop, now, "maintenance.scheduler.stop.date.must.be.after.now", errors);
        final ZonedDateTime restart = read("restartDate", restartDate, restartTime, errors);
        checkFuture(
                "restartDate",
                restart,
                now,
                "maintenance.scheduler.restart.date.must.be.after.now",
                errors);
        if (stop != null && restart != null && !restart.isAfter(stop)) {
            errors.rejectValue(
                    "restartDate", "maintenance.scheduler.restart.date.must.be.after.stop.date");
        }
        setMaintenance(form, stop, restart);
    }

    /** Stores the times in UTC, because the format for other zones has no place for a minus. */
    private static void setMaintenance(
            PortletDefinitionForm form,
            @Nullable ZonedDateTime stop,
            @Nullable ZonedDateTime restart) {
        form.setStopImmediately(stop == null);
        form.setStopDate(stop != null ? inUtc(stop).format(STORED_DATE) : null);
        form.setStopTime(stop != null ? inUtc(stop).format(STORED_TIME) : null);
        form.setRestartManually(restart == null);
        form.setRestartDate(restart != null ? inUtc(restart).format(STORED_DATE) : null);
        form.setRestartTime(restart != null ? inUtc(restart).format(STORED_TIME) : null);
        form.setTimezoneOffsetInHours("0");
    }

    private static ZonedDateTime inUtc(ZonedDateTime time) {
        return time.withZoneSameInstant(ZoneOffset.UTC);
    }

    private static @Nullable LocalDateTime readStored(
            @Nullable String date, @Nullable String time, @Nullable String hoursBehindUtc) {
        if (date == null || date.isBlank()) {
            return null;
        }
        try {
            final double hours =
                    hoursBehindUtc == null || hoursBehindUtc.isBlank()
                            ? 0
                            : Double.parseDouble(hoursBehindUtc);
            return LocalDateTime.parse(
                            date + " " + (time == null || time.isBlank() ? "00:00" : time), STORED)
                    .plusMinutes(Math.round(hours * 60))
                    .atOffset(ZoneOffset.UTC)
                    .atZoneSameInstant(ZoneId.systemDefault())
                    .toLocalDateTime();
        } catch (DateTimeParseException | NumberFormatException e) {
            // The scheduler can't read it either
            return null;
        }
    }

    private static @Nullable LocalDateTime toLocal(@Nullable Date date) {
        return date != null
                ? LocalDateTime.ofInstant(date.toInstant(), ZoneId.systemDefault())
                : null;
    }

    private static String dateOf(@Nullable LocalDateTime time) {
        return time != null ? time.toLocalDate().toString() : "";
    }

    private static String timeOf(@Nullable LocalDateTime time) {
        return time != null ? time.format(STORED_TIME) : "";
    }

    /** The time is optional, and is midnight then. */
    private static @Nullable ZonedDateTime read(
            String field, String date, String time, Errors errors) {
        if (date.isBlank() && time.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(date.trim())
                    .atTime(time.isBlank() ? LocalTime.MIDNIGHT : LocalTime.parse(time.trim()))
                    .atZone(ZoneId.systemDefault());
        } catch (DateTimeParseException e) {
            errors.rejectValue(field, "admin.portlet-administration.date.invalid");
            return null;
        }
    }

    private static void checkFuture(
            String field, @Nullable ZonedDateTime time, Instant now, String code, Errors errors) {
        if (time != null && !time.toInstant().isAfter(now)) {
            errors.rejectValue(field, code);
        }
    }

    private static void checkText(
            String field, String value, int maxLength, String missing, Errors errors) {
        if (value.isBlank()) {
            errors.rejectValue(field, missing);
        }
        checkLength(field, value, maxLength, errors);
    }

    /** Counts characters, not UTF-16 units, as the columns do (MOD-I272). */
    private static void checkLength(String field, String value, int maxLength, Errors errors) {
        if (value.codePointCount(0, value.length()) > maxLength) {
            errors.rejectValue(field, "field.too.long", new Object[] {maxLength}, null);
        }
    }

    private static String nullToEmpty(@Nullable String value) {
        return value != null ? value : "";
    }

    public @Nullable PortletLifecycleState getState() {
        return state;
    }

    public void setState(@Nullable PortletLifecycleState state) {
        this.state = state;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getFname() {
        return fname;
    }

    public void setFname(String fname) {
        this.fname = fname;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getTimeout() {
        return timeout;
    }

    public void setTimeout(String timeout) {
        this.timeout = timeout;
    }

    public String getPublishDate() {
        return publishDate;
    }

    public void setPublishDate(String publishDate) {
        this.publishDate = publishDate;
    }

    public String getPublishTime() {
        return publishTime;
    }

    public void setPublishTime(String publishTime) {
        this.publishTime = publishTime;
    }

    public String getExpirationDate() {
        return expirationDate;
    }

    public void setExpirationDate(String expirationDate) {
        this.expirationDate = expirationDate;
    }

    public String getExpirationTime() {
        return expirationTime;
    }

    public void setExpirationTime(String expirationTime) {
        this.expirationTime = expirationTime;
    }

    public String getMaintenanceMessage() {
        return maintenanceMessage;
    }

    public void setMaintenanceMessage(String maintenanceMessage) {
        this.maintenanceMessage = maintenanceMessage;
    }

    public String getStopDate() {
        return stopDate;
    }

    public void setStopDate(String stopDate) {
        this.stopDate = stopDate;
    }

    public String getStopTime() {
        return stopTime;
    }

    public void setStopTime(String stopTime) {
        this.stopTime = stopTime;
    }

    public String getRestartDate() {
        return restartDate;
    }

    public void setRestartDate(String restartDate) {
        this.restartDate = restartDate;
    }

    public String getRestartTime() {
        return restartTime;
    }

    public void setRestartTime(String restartTime) {
        this.restartTime = restartTime;
    }

    public boolean isEditable() {
        return editable;
    }

    public void setEditable(boolean editable) {
        this.editable = editable;
    }

    public boolean isConfigurable() {
        return configurable;
    }

    public void setConfigurable(boolean configurable) {
        this.configurable = configurable;
    }

    public boolean isHasHelp() {
        return hasHelp;
    }

    public void setHasHelp(boolean hasHelp) {
        this.hasHelp = hasHelp;
    }

    public boolean isHasAbout() {
        return hasAbout;
    }

    public void setHasAbout(boolean hasAbout) {
        this.hasAbout = hasAbout;
    }

    public boolean isCancelMaintenance() {
        return cancelMaintenance;
    }

    public void setCancelMaintenance(boolean cancelMaintenance) {
        this.cancelMaintenance = cancelMaintenance;
    }
}
