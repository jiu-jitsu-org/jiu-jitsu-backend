package com.jiujitsu.api.global.fcm.entity;

import com.jiujitsu.api.domain.user.entity.UserAppInfo;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.LocalDateTime;

@Entity
@Table(name = "push_send_log")
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EntityListeners(AuditingEntityListener.class)
public class PushSendLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column
    private Boolean isSuccess;

    @Column
    private String errorCode;

    @Column
    private String errorMessage;

    @Column
    @Enumerated(EnumType.STRING)
    private FcmPushType pushType;

    @Column
    private String title;

    @Column
    private String body;

    @Column
    @Enumerated(EnumType.STRING)
    private PushActionType pushActionType;

    @Column
    private String data;

    @CreatedDate
    @Column(nullable = false, updatable = false)
    private LocalDateTime sentAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_app_info_id", nullable = true)
    @OnDelete(action = OnDeleteAction.SET_NULL)
    private UserAppInfo userAppInfo;
}
