package com.example.reviewtracker.mapper;

import java.util.List;
import java.util.Optional;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.example.reviewtracker.domain.FindingDetail;
import com.example.reviewtracker.domain.FindingFilter;
import com.example.reviewtracker.domain.FindingHistory;
import com.example.reviewtracker.domain.FindingSummary;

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
                   r.name AS reporter_name, a.name AS assignee_name, f.due_date, f.resolution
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
}
