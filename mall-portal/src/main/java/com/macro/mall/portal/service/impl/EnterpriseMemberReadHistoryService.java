package com.macro.mall.portal.service.impl;

import com.macro.mall.mapper.PmsProductMapper;
import com.macro.mall.model.PmsProduct;
import com.macro.mall.model.UmsMember;
import com.macro.mall.portal.domain.MemberReadHistory;
import com.macro.mall.portal.service.MemberReadHistoryService;
import com.macro.mall.portal.service.UmsMemberService;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
@Profile("enterprise-local")
public class EnterpriseMemberReadHistoryService implements MemberReadHistoryService {

    private final JdbcTemplate jdbc;
    private final PmsProductMapper products;
    private final UmsMemberService members;

    public EnterpriseMemberReadHistoryService(JdbcTemplate jdbc, PmsProductMapper products,
            UmsMemberService members) {
        this.jdbc = jdbc;
        this.products = products;
        this.members = members;
    }

    @Override
    public int create(MemberReadHistory history) {
        if (history == null || history.getProductId() == null) {
            return 0;
        }
        PmsProduct product = products.selectByPrimaryKey(history.getProductId());
        if (product == null || Integer.valueOf(1).equals(product.getDeleteStatus())) {
            return 0;
        }
        UmsMember member = members.getCurrentMember();
        int changed = jdbc.update("""
                INSERT INTO ec_member_read_history
                    (member_id, member_nickname, member_icon, product_id, product_name,
                     product_pic, product_sub_title, product_price, create_time)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE
                    member_nickname=VALUES(member_nickname), member_icon=VALUES(member_icon),
                    product_name=VALUES(product_name), product_pic=VALUES(product_pic),
                    product_sub_title=VALUES(product_sub_title), product_price=VALUES(product_price),
                    create_time=VALUES(create_time)
                """, member.getId(), member.getNickname(), member.getIcon(), product.getId(),
                product.getName(), product.getPic(), product.getSubTitle(), String.valueOf(product.getPrice()),
                new Date());
        return changed > 0 ? 1 : 0;
    }

    @Override
    public int delete(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        long memberId = members.getCurrentMember().getId();
        int deleted = 0;
        for (String id : ids) {
            try {
                deleted += jdbc.update("DELETE FROM ec_member_read_history WHERE id=? AND member_id=?",
                        Long.parseLong(id), memberId);
            } catch (NumberFormatException ignored) {
                // Ignore malformed external identifiers without widening the delete scope.
            }
        }
        return deleted;
    }

    @Override
    public Page<MemberReadHistory> list(Integer pageNum, Integer pageSize) {
        int page = Math.max(1, pageNum == null ? 1 : pageNum);
        int size = Math.min(100, Math.max(1, pageSize == null ? 5 : pageSize));
        long memberId = members.getCurrentMember().getId();
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM ec_member_read_history WHERE member_id=?",
                Long.class, memberId);
        List<MemberReadHistory> content = jdbc.query("""
                SELECT * FROM ec_member_read_history WHERE member_id=?
                ORDER BY create_time DESC, id DESC LIMIT ? OFFSET ?
                """, this::mapHistory, memberId, size, (page - 1) * size);
        return new PageImpl<>(content, PageRequest.of(page - 1, size), total == null ? 0 : total);
    }

    @Override
    public void clear() {
        jdbc.update("DELETE FROM ec_member_read_history WHERE member_id=?",
                members.getCurrentMember().getId());
    }

    private MemberReadHistory mapHistory(ResultSet rs, int rowNum) throws SQLException {
        MemberReadHistory history = new MemberReadHistory();
        history.setId(String.valueOf(rs.getLong("id")));
        history.setMemberId(rs.getLong("member_id"));
        history.setMemberNickname(rs.getString("member_nickname"));
        history.setMemberIcon(rs.getString("member_icon"));
        history.setProductId(rs.getLong("product_id"));
        history.setProductName(rs.getString("product_name"));
        history.setProductPic(rs.getString("product_pic"));
        history.setProductSubTitle(rs.getString("product_sub_title"));
        history.setProductPrice(rs.getString("product_price"));
        history.setCreateTime(rs.getTimestamp("create_time"));
        return history;
    }
}
