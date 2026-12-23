package com.mi.goffer.dto.req;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/23
 * @Description: 用户预览并单次授权分析的本人感受
 */
@Getter
@Setter
public class ReflectionDTO {
    @NotNull
    @AssertTrue
    private Boolean consent;

    @NotNull
    @Size(max = 1200)
    private String statement;
}
