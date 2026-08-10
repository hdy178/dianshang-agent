package com.macro.mall.portal.service.impl;

import com.macro.mall.mapper.PmsProductMapper;
import com.macro.mall.model.PmsProduct;
import com.macro.mall.model.UmsMember;
import com.macro.mall.portal.domain.MemberProductCollection;
import com.macro.mall.portal.service.MemberCollectionService;
import com.macro.mall.portal.service.UmsMemberService;
import java.sql.ResultSet;
import java.sql.SQLException;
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
public class EnterpriseMemberCollectionService implements MemberCollectionService {

    private final JdbcTemplate jdbc;
    private final PmsProductMapper products;
    private final UmsMemberService members;

    public EnterpriseMemberCollectionService(JdbcTemplate jdbc, PmsProductMapper products,
            UmsMemberService members) {
        this.jdbc = jdbc;
        this.products = products;
        this.members = members;
    }

    @Override
    public int add(MemberProductCollection collection) {
        if (collection == null || collection.getProductId() == null) {
            return 0;
        }
        PmsProduct product = products.selectByPrimaryKey(collection.getProductId());
        if (product == null || Integer.valueOf(1).equals(product.getDeleteStatus())) {
            return 0;
        }
        UmsMember member = members.getCurrentMember();
        return jdbc.update("""
                INSERT IGNORE INTO ec_member_product_collection
                    (member_id, member_nickname, member_icon, product_id, product_name,
                     product_pic, product_sub_title, product_price, create_time)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, member.getId(), member.getNickname(), member.getIcon(), product.getId(), product.getName(),
                product.getPic(), product.getSubTitle(), String.valueOf(product.getPrice()), new Date());
    }

    @Override
    public int delete(Long productId) {
        if (productId == null) {
            return 0;
        }
        return jdbc.update("DELETE FROM ec_member_product_collection WHERE member_id=? AND product_id=?",
                members.getCurrentMember().getId(), productId);
    }

    @Override
    public Page<MemberProductCollection> list(Integer pageNum, Integer pageSize) {
        int page = Math.max(1, pageNum == null ? 1 : pageNum);
        int size = Math.min(100, Math.max(1, pageSize == null ? 5 : pageSize));
        long memberId = members.getCurrentMember().getId();
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM ec_member_product_collection WHERE member_id=?",
                Long.class, memberId);
        List<MemberProductCollection> content = jdbc.query("""
                SELECT * FROM ec_member_product_collection WHERE member_id=?
                ORDER BY create_time DESC, id DESC LIMIT ? OFFSET ?
                """, this::mapCollection, memberId, size, (page - 1) * size);
        return new PageImpl<>(content, PageRequest.of(page - 1, size), total == null ? 0 : total);
    }

    @Override
    public MemberProductCollection detail(Long productId) {
        if (productId == null) {
            return null;
        }
        List<MemberProductCollection> found = jdbc.query("""
                SELECT * FROM ec_member_product_collection WHERE member_id=? AND product_id=? LIMIT 1
                """, this::mapCollection, members.getCurrentMember().getId(), productId);
        return found.isEmpty() ? null : found.get(0);
    }

    @Override
    public void clear() {
        jdbc.update("DELETE FROM ec_member_product_collection WHERE member_id=?",
                members.getCurrentMember().getId());
    }

    private MemberProductCollection mapCollection(ResultSet rs, int rowNum) throws SQLException {
        MemberProductCollection collection = new MemberProductCollection();
        collection.setId(String.valueOf(rs.getLong("id")));
        collection.setMemberId(rs.getLong("member_id"));
        collection.setMemberNickname(rs.getString("member_nickname"));
        collection.setMemberIcon(rs.getString("member_icon"));
        collection.setProductId(rs.getLong("product_id"));
        collection.setProductName(rs.getString("product_name"));
        collection.setProductPic(rs.getString("product_pic"));
        collection.setProductSubTitle(rs.getString("product_sub_title"));
        collection.setProductPrice(rs.getString("product_price"));
        collection.setCreateTime(rs.getTimestamp("create_time"));
        return collection;
    }
}
