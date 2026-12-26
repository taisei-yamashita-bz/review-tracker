package com.example.reviewtracker.mapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import com.example.reviewtracker.domain.FindingDetail;
import com.example.reviewtracker.domain.FindingFilter;
import com.example.reviewtracker.domain.FindingHistory;
import com.example.reviewtracker.domain.FindingStatus;
import com.example.reviewtracker.domain.FindingSummary;
import com.example.reviewtracker.domain.NewFinding;

@Mapper
public interface FindingMapper {

    /** 一覧と件数で条件がずれないよう、同じ文字列を使う。指定された条件だけを付ける。 */
    String FILTER = """
            <where>
              <if test="filter.status != null">AND f.status = #{filter.status}</if>
              <if test="filter.assigneeId != null">AND f.assignee_id = #{filter.assigneeId}</if>
              <if test="filter.severity != null">AND f.severity = #{filter.severity}</if>
            </where>
            """;

    /**
     * 未完了を先、完了を後にする（docs/03）。f.status = 'DONE' は、未完了なら0、完了なら1になる。
     * 同じ期限の指摘もf.idで順番が決まるため、ページをまたいだ重複や抜けが起きない。
     */
    @Select("<script>" + """
            SELECT f.id, d.name AS document_name, d.edition AS document_edition,
                   f.location, f.severity, f.status, u.name AS assignee_name, f.due_date
              FROM findings f
              JOIN documents d ON d.id = f.document_id
              JOIN users u ON u.id = f.assignee_id
            """ + FILTER + """
             ORDER BY f.status = 'DONE', f.due_date, f.id
             LIMIT #{limit} OFFSET #{offset}
            """ + "</script>")
    List<FindingSummary> findPage(@Param("filter") FindingFilter filter,
            @Param("limit") int limit, @Param("offset") int offset);

    @Select("<script>SELECT COUNT(*) FROM findings f " + FILTER + "</script>")
    int count(@Param("filter") FindingFilter filter);

    @Select("""
            SELECT f.id, d.name AS document_name, d.edition AS document_edition,
                   f.location, f.content, f.severity, f.status,
                   r.name AS reporter_name, f.assignee_id, a.name AS assignee_name, f.due_date,
                   f.resolution, f.version
              FROM findings f
              JOIN documents d ON d.id = f.document_id
              JOIN users r ON r.id = f.reporter_id
              JOIN users a ON a.id = f.assignee_id
             WHERE f.id = #{id}
            """)
    Optional<FindingDetail> findDetail(@Param("id") long id);

    /** 新しい順。同じ日時なら、後から登録した行を先にする（docs/03）。 */
    @Select("""
            SELECT h.from_status, h.to_status, h.comment, u.name AS operator_name, h.operated_at
              FROM finding_histories h
              JOIN users u ON u.id = h.operator_id
             WHERE h.finding_id = #{findingId}
             ORDER BY h.operated_at DESC, h.id DESC
            """)
    List<FindingHistory> findHistories(@Param("findingId") long findingId);

    /** createdAtはUTC。 */
    @Insert("""
            INSERT INTO findings (document_id, location, content, severity, status, reporter_id,
                                  assignee_id, due_date, created_at, updated_at)
            VALUES (#{finding.documentId}, #{finding.location}, #{finding.content}, #{finding.severity},
                    #{status}, #{reporterId}, #{finding.assigneeId}, #{finding.dueDate},
                    #{createdAt}, #{createdAt})
            """)
    int insert(@Param("finding") NewFinding finding, @Param("status") FindingStatus status,
            @Param("reporterId") long reporterId, @Param("createdAt") LocalDateTime createdAt);

    /**
     * versionが一致する場合だけ更新する。0件なら、先に別の更新があった。
     * resolutionがnullなら、前の対応内容を残す。updatedAtはUTC。
     */
    @Update("""
            <script>
            UPDATE findings
               SET status = #{status},
                   <if test="resolution != null">resolution = #{resolution},</if>
                   version = version + 1,
                   updated_at = #{updatedAt}
             WHERE id = #{id} AND version = #{version}
            </script>
            """)
    int updateStatus(@Param("id") long id, @Param("version") int version, @Param("status") FindingStatus status,
            @Param("resolution") String resolution, @Param("updatedAt") LocalDateTime updatedAt);

    /** 直前に登録した行のID。同じトランザクションの中で呼ぶ。 */
    @Select("SELECT LAST_INSERT_ID()")
    long lastInsertId();

    /** fromStatusは登録時だけnull。operatedAtはUTC。 */
    @Insert("""
            INSERT INTO finding_histories (finding_id, from_status, to_status, comment, operator_id, operated_at)
            VALUES (#{findingId}, #{fromStatus}, #{toStatus}, #{comment}, #{operatorId}, #{operatedAt})
            """)
    int insertHistory(@Param("findingId") long findingId, @Param("fromStatus") FindingStatus fromStatus,
            @Param("toStatus") FindingStatus toStatus, @Param("comment") String comment,
            @Param("operatorId") long operatorId, @Param("operatedAt") LocalDateTime operatedAt);
}
