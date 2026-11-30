package com.voydia.flowdesk.ticket;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("tickets")
public class TicketEntity {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String ticketNo;
    private String title;
    private String description;
    private Long categoryId;
    private Long requesterId;
    private Long departmentId;
    private Long assigneeId;
    private String priority;
    private String status;
    private LocalDateTime slaDueAt;
    private Boolean slaEscalated;
    private Long version;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime resolvedAt;
    private LocalDateTime closedAt;
}
