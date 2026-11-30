package com.voydia.flowdesk.ticket;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("ticket_histories")
public class TicketHistoryEntity {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long ticketId;
    private Long actorId;
    private String action;
    private String fromStatus;
    private String toStatus;
    private String note;
}
