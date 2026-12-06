package com.example.csagent.auth.sms;

import com.example.csagent.auth.vo.SmsSendVO;
import com.example.csagent.common.BizException;
import com.example.csagent.common.ErrorCode;
import com.example.csagent.customer.entity.Customer;
import com.example.csagent.customer.mapper.CustomerMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SmsCodeServiceTest {

    @Mock
    CustomerMapper customerMapper;

    @Mock
    SmsSender smsSender;

    private SmsCodeService service() {
        return new SmsCodeService(customerMapper, smsSender, 6, 300, 60, 5, true);
    }

    @Test
    @DisplayName("注册场景：未注册手机号可发送，并带回 debugCode")
    void sendRegisterOk() {
        when(customerMapper.selectOne(any())).thenReturn(null);
        SmsCodeService svc = service();

        SmsSendVO vo = svc.send("13900001111", SmsScene.REGISTER);

        assertThat(vo.expireSeconds()).isEqualTo(300);
        assertThat(vo.resendAfterSeconds()).isEqualTo(60);
        assertThat(vo.debugCode()).hasSize(6);
        svc.verifyAndConsume("13900001111", SmsScene.REGISTER, vo.debugCode());
    }

    @Test
    @DisplayName("注册场景：已注册手机号拒绝发送")
    void sendRegisterRejectedWhenExists() {
        Customer c = new Customer();
        c.setId(1L);
        c.setPhone("13900001111");
        when(customerMapper.selectOne(any())).thenReturn(c);

        assertThatThrownBy(() -> service().send("13900001111", SmsScene.REGISTER))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode())
                        .isEqualTo(ErrorCode.CONFLICT.getCode()));
    }

    @Test
    @DisplayName("60 秒内不可重复发送")
    void resendTooFast() {
        when(customerMapper.selectOne(any())).thenReturn(null);
        SmsCodeService svc = service();
        svc.send("13900002222", SmsScene.REGISTER);

        assertThatThrownBy(() -> svc.send("13900002222", SmsScene.REGISTER))
                .isInstanceOf(BizException.class)
                .satisfies(e -> {
                    assertThat(((BizException) e).getCode())
                            .isEqualTo(ErrorCode.TOO_MANY_REQUESTS.getCode());
                    assertThat(e.getMessage()).contains("发送过于频繁");
                });
    }
}
