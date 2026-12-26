package com.example.reviewtracker.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.example.reviewtracker.domain.FindingFilter;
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
}
