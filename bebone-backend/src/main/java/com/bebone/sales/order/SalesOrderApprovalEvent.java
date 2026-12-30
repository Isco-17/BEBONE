package com.bebone.sales.order;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "sales_order_approval_events")
public class SalesOrderApprovalEvent {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "sales_order_id", nullable = false)
    private Long salesOrderId;
    @Column(nullable = false, length = 40)
    private String action;
    @Column(name = "actor_id", nullable = false)
    private Long actorId;
    @Column(name = "actor_username", length = 80)
    private String actorUsername;
    @Column(length = 1000)
    private String comment;
    @Column(name = "action_at", nullable = false)
    private OffsetDateTime actionAt;

    protected SalesOrderApprovalEvent() {}
    public SalesOrderApprovalEvent(Long salesOrderId, String action, Long actorId, String actorUsername, String comment) {
        this.salesOrderId = salesOrderId; this.action = action; this.actorId = actorId;
        this.actorUsername = actorUsername; this.comment = comment; this.actionAt = OffsetDateTime.now(ZoneOffset.UTC);
    }
    public Long getId() { return id; }
    public Long getSalesOrderId() { return salesOrderId; }
    public String getAction() { return action; }
    public Long getActorId() { return actorId; }
    public String getActorUsername() { return actorUsername; }
    public String getComment() { return comment; }
    public OffsetDateTime getActionAt() { return actionAt; }
}
