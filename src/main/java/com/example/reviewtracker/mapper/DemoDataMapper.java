package com.example.reviewtracker.mapper;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.example.reviewtracker.domain.FindingStatus;
import com.example.reviewtracker.domain.Severity;

/**
 * 架空の初期データの登録だけに使う。
 * 途中の状態の指摘をそのまま登録できるため、通常の処理からは使わない。
 */
@Mapper
public interface DemoDataMapper {

    record NewFinding(long documentId, String location, String content, Severity severity,
            FindingStatus status, long reporterId, long assigneeId, LocalDate dueDate,
            String resolution, int version, LocalDateTime createdAt, LocalDateTime updatedAt) {
    }

    record NewHistory(long findingId, FindingStatus fromStatus, FindingStatus toStatus,
            String comment, long operatorId, LocalDateTime operatedAt) {
    }

    @Select("SELECT id FROM documents WHERE name = #{name} AND edition = #{edition}")
    Optional<Long> findDocumentId(@Param("name") String name, @Param("edition") String edition);

    @Insert("INSERT INTO documents (name, edition) VALUES (#{name}, #{edition})")
    int insertDocument(@Param("name") String name, @Param("edition") String edition);

    @Insert("""
            INSERT INTO findings (document_id, location, content, severity, status, reporter_id,
                                  assignee_id, due_date, resolution, version, created_at, updated_at)
            VALUES (#{documentId}, #{location}, #{content}, #{severity}, #{status}, #{reporterId},
                    #{assigneeId}, #{dueDate}, #{resolution}, #{version}, #{createdAt}, #{updatedAt})
            """)
    int insertFinding(NewFinding finding);

    @Insert("""
            INSERT INTO finding_histories (finding_id, from_status, to_status, comment, operator_id, operated_at)
            VALUES (#{findingId}, #{fromStatus}, #{toStatus}, #{comment}, #{operatorId}, #{operatedAt})
            """)
    int insertHistory(NewHistory history);

    /** 直前に登録した行のID。同じトランザクションの中で呼ぶ。 */
    @Select("SELECT LAST_INSERT_ID()")
    long lastInsertId();
}
