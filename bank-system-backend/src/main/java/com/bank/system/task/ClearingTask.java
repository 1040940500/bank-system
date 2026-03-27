package com.bank.system.task;

import com.bank.system.entity.TransactionLog;
import com.bank.system.mapper.TransactionLogMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 跨行清算引擎：负责处理处于中间态的在途转账单
 * 模拟中央银行清算系统的异步对冲逻辑
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClearingTask {

    private final TransactionLogMapper logDao;

    /**
     * 周期性执行清算任务
     * 设置：固定频率 20 秒，处理状态为“处理中”的支付指令
     */
    @Scheduled(fixedDelay = 20000)
    public void executeSettlementCycle() {
        // 检索处于挂起状态的支付指令
        List<TransactionLog> pendingList = logDao.selectList(
                Wrappers.lambdaQuery(TransactionLog.class)
                        .eq(TransactionLog::getStatus, "PROCESSING")
        );

        if (pendingList == null || pendingList.isEmpty()) {
            return;
        }

        log.info("[清算节点] 捕获待核销指令 {} 笔，开始进入清算链路...", pendingList.size());

        pendingList.forEach(this::performSingleClearing);

        log.info("[清算节点] 当前批次指令流转完成");
    }

    /**
     * 单笔流水清算逻辑封装
     */
    private void performSingleClearing(TransactionLog txRecord) {
        // 使用高性能随机数生成器模拟业务成功率（约 85% 成功率）
        double probability = ThreadLocalRandom.current().nextDouble();

        if (probability < 0.85) {
            txRecord.setStatus("SUCCESS");
            txRecord.setRemark("清算系统回执：资金轧差完成，指令已核销");
        } else {
            txRecord.setStatus("FAILED");
            txRecord.setRemark("清算系统异常：对方行联行号校验失败或网络熔断");
            // 生产环境下通常会在此处触发冲正（Refund）流程
        }

        // 持久化状态变更
        logDao.updateById(txRecord);
        log.debug(" >> 指令 ID: {} 状态变更完成 -> {}", txRecord.getId(), txRecord.getStatus());
    }
}