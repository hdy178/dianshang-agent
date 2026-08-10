package com.macro.mall.portal.service.impl;

import com.macro.mall.mapper.PmsBrandMapper;
import com.macro.mall.model.PmsBrand;
import com.macro.mall.model.UmsMember;
import com.macro.mall.portal.domain.MemberBrandAttention;
import com.macro.mall.portal.service.MemberAttentionService;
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
public class EnterpriseMemberAttentionService implements MemberAttentionService {

    private final JdbcTemplate jdbc;
    private final PmsBrandMapper brands;
    private final UmsMemberService members;

    public EnterpriseMemberAttentionService(JdbcTemplate jdbc, PmsBrandMapper brands,
            UmsMemberService members) {
        this.jdbc = jdbc;
        this.brands = brands;
        this.members = members;
    }

    @Override
    public int add(MemberBrandAttention attention) {
        if (attention == null || attention.getBrandId() == null) {
            return 0;
        }
        PmsBrand brand = brands.selectByPrimaryKey(attention.getBrandId());
        if (brand == null) {
            return 0;
        }
        UmsMember member = members.getCurrentMember();
        return jdbc.update("""
                INSERT IGNORE INTO ec_member_brand_attention
                    (member_id, member_nickname, member_icon, brand_id, brand_name,
                     brand_logo, brand_city, create_time)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, member.getId(), member.getNickname(), member.getIcon(), brand.getId(), brand.getName(),
                brand.getLogo(), null, new Date());
    }

    @Override
    public int delete(Long brandId) {
        if (brandId == null) {
            return 0;
        }
        return jdbc.update("DELETE FROM ec_member_brand_attention WHERE member_id=? AND brand_id=?",
                members.getCurrentMember().getId(), brandId);
    }

    @Override
    public Page<MemberBrandAttention> list(Integer pageNum, Integer pageSize) {
        int page = Math.max(1, pageNum == null ? 1 : pageNum);
        int size = Math.min(100, Math.max(1, pageSize == null ? 5 : pageSize));
        long memberId = members.getCurrentMember().getId();
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM ec_member_brand_attention WHERE member_id=?",
                Long.class, memberId);
        List<MemberBrandAttention> content = jdbc.query("""
                SELECT * FROM ec_member_brand_attention WHERE member_id=?
                ORDER BY create_time DESC, id DESC LIMIT ? OFFSET ?
                """, this::mapAttention, memberId, size, (page - 1) * size);
        return new PageImpl<>(content, PageRequest.of(page - 1, size), total == null ? 0 : total);
    }

    @Override
    public MemberBrandAttention detail(Long brandId) {
        if (brandId == null) {
            return null;
        }
        List<MemberBrandAttention> found = jdbc.query("""
                SELECT * FROM ec_member_brand_attention WHERE member_id=? AND brand_id=? LIMIT 1
                """, this::mapAttention, members.getCurrentMember().getId(), brandId);
        return found.isEmpty() ? null : found.get(0);
    }

    @Override
    public void clear() {
        jdbc.update("DELETE FROM ec_member_brand_attention WHERE member_id=?",
                members.getCurrentMember().getId());
    }

    private MemberBrandAttention mapAttention(ResultSet rs, int rowNum) throws SQLException {
        MemberBrandAttention attention = new MemberBrandAttention();
        attention.setId(String.valueOf(rs.getLong("id")));
        attention.setMemberId(rs.getLong("member_id"));
        attention.setMemberNickname(rs.getString("member_nickname"));
        attention.setMemberIcon(rs.getString("member_icon"));
        attention.setBrandId(rs.getLong("brand_id"));
        attention.setBrandName(rs.getString("brand_name"));
        attention.setBrandLogo(rs.getString("brand_logo"));
        attention.setBrandCity(rs.getString("brand_city"));
        attention.setCreateTime(rs.getTimestamp("create_time"));
        return attention;
    }
}
