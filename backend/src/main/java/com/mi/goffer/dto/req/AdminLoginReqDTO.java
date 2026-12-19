package com.mi.goffer.dto.req;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 管理员登录请求
 */
@Getter
@Setter
public class AdminLoginReqDTO {

    /**
     * 管理员账号
     */
    @NotBlank
    @Size(max = 64)
    private String username;

    /**
     * 登录密码
     */
    @NotBlank
    @Size(max = 128)
    private String password;
}
