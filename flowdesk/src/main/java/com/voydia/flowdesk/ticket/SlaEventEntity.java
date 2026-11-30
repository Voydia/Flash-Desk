package com.voydia.flowdesk.ticket;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("sla_events")
public class SlaEventEntity {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long ticketId;
    private String eventKey;
    private String eventType;
    private String details;
}
