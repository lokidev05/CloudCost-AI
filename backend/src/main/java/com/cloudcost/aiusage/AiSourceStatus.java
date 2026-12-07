package com.cloudcost.aiusage;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name="ai_source_status",uniqueConstraints=@UniqueConstraint(name="uk_ai_source_status",
    columnNames={"workspace_id","provider_id","source_id"}))
public class AiSourceStatus {
    @Id private UUID id;
    @Column(name="workspace_id",nullable=false,length=100) private String workspaceId;
    @Column(name="provider_id",nullable=false,length=64) private String providerId;
    @Column(name="source_id",nullable=false,length=80) private String sourceId;
    @Column(name="connection_status",nullable=false,length=32) private String connectionStatus;
    @Column(name="last_successful_batch_at",nullable=false) private Instant lastSuccessfulBatchAt;
    @Column(name="last_event_at") private Instant lastEventAt;
    protected AiSourceStatus() {}
    AiSourceStatus(String workspaceId,String providerId,String sourceId,Instant acceptedAt,Instant lastEventAt) {
        this.id=UUID.randomUUID();this.workspaceId=workspaceId;this.providerId=providerId;this.sourceId=sourceId;
        this.connectionStatus="RECEIVING";this.lastSuccessfulBatchAt=acceptedAt;this.lastEventAt=lastEventAt;
    }
    public void received(Instant acceptedAt,Instant eventAt) {
        this.connectionStatus="RECEIVING";this.lastSuccessfulBatchAt=acceptedAt;
        if(eventAt!=null && (lastEventAt==null || eventAt.isAfter(lastEventAt))) this.lastEventAt=eventAt;
    }
    public UUID getId(){return id;} public String getWorkspaceId(){return workspaceId;} public String getProviderId(){return providerId;}
    public String getSourceId(){return sourceId;} public String getConnectionStatus(){return connectionStatus;}
    public Instant getLastSuccessfulBatchAt(){return lastSuccessfulBatchAt;} public Instant getLastEventAt(){return lastEventAt;}
}
