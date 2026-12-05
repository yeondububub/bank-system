package com.bank.system.api.config

import com.bank.system.domain.user.UserRepository
import com.bank.system.domain.user.UserService
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class UserDomainConfig {
    @Bean
    fun userService(userRepository: UserRepository): UserService {
        return UserService(userRepository)
    }
}
