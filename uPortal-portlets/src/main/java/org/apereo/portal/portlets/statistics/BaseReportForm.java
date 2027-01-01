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
package org.apereo.portal.portlets.statistics;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.apereo.portal.events.aggr.AggregationInterval;

public abstract class BaseReportForm {
    public enum OutputFormat {
        json,
        csv,
        html;
    }

    private OutputFormat format = OutputFormat.json;
    private LocalDate start;
    private LocalDate end;
    private AggregationInterval interval;
    private List<Long> groups = new ArrayList<Long>();

    public final OutputFormat getFormat() {
        return format;
    }

    public final void setFormat(OutputFormat format) {
        this.format = format;
    }

    @JsonSerialize(using = YearMonthDaySerializer.class)
    public final LocalDate getStart() {
        return start;
    }

    public final void setStart(LocalDate start) {
        this.start = start;
    }

    @JsonSerialize(using = YearMonthDaySerializer.class)
    public final LocalDate getEnd() {
        return end;
    }

    public final void setEnd(LocalDate end) {
        this.end = end;
    }

    public final AggregationInterval getInterval() {
        return interval;
    }

    public final void setInterval(AggregationInterval interval) {
        this.interval = interval;
    }

    public final List<Long> getGroups() {
        return groups;
    }

    public final void setGroups(List<Long> groups) {
        this.groups = groups;
    }

    /**
     * Writes a date as {@code [2026,10,1]}. The report's model, this form included, is also the
     * JSON answer that the charts read, and Jackson wrote Joda-Time's {@code DateMidnight} this way
     * in uPortal 5.
     */
    static final class YearMonthDaySerializer extends StdSerializer<LocalDate> {
        private static final long serialVersionUID = 1L;

        YearMonthDaySerializer() {
            super(LocalDate.class);
        }

        @Override
        public void serialize(LocalDate value, JsonGenerator gen, SerializerProvider provider)
                throws IOException {
            gen.writeArray(
                    new int[] {value.getYear(), value.getMonthValue(), value.getDayOfMonth()},
                    0,
                    3);
        }
    }
}
