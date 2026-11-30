package com.voydia.flowdesk.category;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.voydia.flowdesk.common.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class CategoryService {
    private final TicketCategoryMapper mapper;

    public CategoryService(TicketCategoryMapper mapper) { this.mapper = mapper; }

    public List<TicketCategoryEntity> list() {
        return mapper.selectList(Wrappers.<TicketCategoryEntity>lambdaQuery().eq(TicketCategoryEntity::getActive, true).orderByAsc(TicketCategoryEntity::getName));
    }

    @Transactional
    public TicketCategoryEntity create(String name, String description) {
        if (mapper.selectCount(Wrappers.<TicketCategoryEntity>lambdaQuery().eq(TicketCategoryEntity::getName, name)) > 0) {
            throw ApiException.conflict("Category name already exists");
        }
        TicketCategoryEntity category = new TicketCategoryEntity();
        category.setName(name);
        category.setDescription(description);
        category.setActive(true);
        mapper.insert(category);
        return category;
    }

    @Transactional
    public void deactivate(long id) {
        TicketCategoryEntity category = mapper.selectById(id);
        if (category == null) throw ApiException.notFound("Category not found");
        category.setActive(false);
        mapper.updateById(category);
    }
}
