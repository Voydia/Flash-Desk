package com.voydia.flowdesk.config;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.voydia.flowdesk.category.TicketCategoryEntity;
import com.voydia.flowdesk.category.TicketCategoryMapper;
import com.voydia.flowdesk.user.DepartmentEntity;
import com.voydia.flowdesk.user.DepartmentMapper;
import com.voydia.flowdesk.user.UserEntity;
import com.voydia.flowdesk.user.UserMapper;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;

@Configuration
@Profile("dev")
public class DevelopmentDataInitializer {
    @Bean
    ApplicationRunner seedDevelopmentData(DepartmentMapper departments, UserMapper users,
                                          TicketCategoryMapper categories, PasswordEncoder encoder) {
        return args -> {
            DepartmentEntity department = departments.selectOne(Wrappers.<DepartmentEntity>lambdaQuery().eq(DepartmentEntity::getName, "IT Operations"));
            if (department == null) {
                department = new DepartmentEntity(); department.setName("IT Operations"); departments.insert(department);
            }
            if (categories.selectCount(Wrappers.<TicketCategoryEntity>lambdaQuery()) == 0) {
                for (String name : List.of("Hardware", "Software", "Access", "Network")) {
                    TicketCategoryEntity category = new TicketCategoryEntity(); category.setName(name); category.setActive(true); categories.insert(category);
                }
            }
            DepartmentEntity finalDepartment = department;
            seed(users, encoder, "admin.demo", "Local Demo Admin", "admin.demo@flowdesk.local", "ADMIN", finalDepartment.getId());
            seed(users, encoder, "supervisor.demo", "Local Demo Supervisor", "supervisor.demo@flowdesk.local", "SUPERVISOR", finalDepartment.getId());
            seed(users, encoder, "agent.demo", "Local Demo Agent", "agent.demo@flowdesk.local", "AGENT", finalDepartment.getId());
            seed(users, encoder, "employee.demo", "Local Demo Employee", "employee.demo@flowdesk.local", "EMPLOYEE", finalDepartment.getId());
        };
    }

    private static void seed(UserMapper users, PasswordEncoder encoder, String username, String displayName,
                             String email, String role, Long departmentId) {
        if (users.selectCount(Wrappers.<UserEntity>lambdaQuery().eq(UserEntity::getUsername, username)) > 0) return;
        UserEntity user = new UserEntity(); user.setUsername(username); user.setPasswordHash(encoder.encode(System.getenv().getOrDefault("FLOWDESK_DEV_PASSWORD", "FlowDeskDev123!")));
        user.setDisplayName(displayName); user.setEmail(email); user.setRole(role); user.setDepartmentId(departmentId); user.setEnabled(true);
        users.insert(user);
    }
}
