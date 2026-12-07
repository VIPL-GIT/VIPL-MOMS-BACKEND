package com.tattvamedha.moms.reporting.overview;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Contract of {@code GET /api/v1/dashboard/overview} (version 1).
 *
 * <p>The server decides the workspace, the widgets and the quick actions from the caller's effective permissions and
 * scope; clients only render what they receive. Widgets the caller may not see are never included (not even as
 * hidden or empty entries). Quick actions carry a fixed {@code actionKey} that clients map to their own screens;
 * the server never sends URLs.</p>
 */
public final class DashboardModels {

    private DashboardModels() {
    }

    public static final String CONTRACT_VERSION = "1";

    /** What the caller is looking at: platform, one organisation, or one hospital. */
    public enum Level { PLATFORM, ORGANISATION, HOSPITAL }

    public enum WidgetType { KPI, METRICS, BREAKDOWN, WORKLIST, TABLE, ALERTS }

    /**
     * AVAILABLE: current figures. STALE: the source did not answer; the last figures are shown with {@code asOf}.
     * UNAVAILABLE: the source did not answer and nothing recent is known (never shown as zero).
     * NO_PERMISSION: the source refused this account (for example care-team or ward rules).
     * NOT_APPLICABLE: does not apply to this account (for example no staff record linked).
     * NOT_INCLUDED: the organisation's subscription does not include it.
     */
    public enum Status { AVAILABLE, STALE, UNAVAILABLE, NO_PERMISSION, NOT_APPLICABLE, NOT_INCLUDED }

    public record Overview(
            String version,
            Instant generatedAt,
            String timezone,
            LocalDate date,
            Context context,
            List<Widget> widgets,
            List<QuickAction> quickActions,
            boolean partial,
            Meta meta) {
    }

    public record Context(
            Level level,
            String workspace,
            String workspaceLabel,
            List<WorkspaceOption> workspaces,
            UUID tenantId,
            UUID hospitalId,
            boolean canChooseHospital,
            boolean staffLinked) {
    }

    public record WorkspaceOption(String key, String label) {
    }

    /**
     * One widget. {@code data} shapes by type:
     * KPI {value, unit?, note?}; METRICS/BREAKDOWN {items:[{key,label,value,unit?,tone?}]};
     * WORKLIST {total, rows:[{id,primary,secondary?,meta?,status?,tone?,time?}]};
     * TABLE {columns:[{key,label,unit?}], rows:[{id,cells:{}}], truncated?}; ALERTS {items:[{level,text,actionKey?}]}.
     */
    public record Widget(
            String id,
            WidgetType type,
            String title,
            String description,
            Status status,
            String message,
            Instant asOf,
            String viewAllKey,
            int order,
            Map<String, Object> data) {
    }

    public record QuickAction(String id, String label, String actionKey) {
    }

    /** Observability of this response (no personal data). */
    public record Meta(int downstreamCalls, long elapsedMs, int widgetCount) {
    }
}
