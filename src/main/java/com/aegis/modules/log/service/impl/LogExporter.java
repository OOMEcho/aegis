package com.aegis.modules.log.service.impl;

import cn.idev.excel.ExcelWriter;
import cn.idev.excel.FastExcel;
import cn.idev.excel.write.metadata.WriteSheet;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import java.util.function.BiFunction;

/**
 * 登录日志和操作日志分批导出工具类
 *
 * @author xuesong.lei
 * @since 2026-12-16
 */
final class LogExporter {

    private static final int BATCH_SIZE = 1000;

    private static final int SHEET_ROWS = 1000000;

    private LogExporter() {
    }

    /**
     * 按时间和主键倒序分批导出日志，每个工作表最多写入100万条数据
     *
     * @param out 输出流
     * @param title 工作表名称
     * @param type 日志实体类型
     * @param fetch 根据上一批最后一条记录和批次大小查询下一批数据，首批游标为空
     * @param <T> 日志实体类型
     * @throws IOException 写入文件失败
     */
    static <T> void write(OutputStream out, String title, Class<T> type,
                          BiFunction<T, Integer, List<T>> fetch) throws IOException {
        try (ExcelWriter writer = FastExcel.write(out, type).build()) {
            WriteSheet sheet = FastExcel.writerSheet(0, title).build();
            T cursor = null;
            long written = 0;
            while (true) {
                List<T> rows = fetch.apply(cursor, BATCH_SIZE);
                if (rows.isEmpty() && written > 0) {
                    return;
                }
                if (written > 0 && written % SHEET_ROWS == 0) {
                    int index = (int) (written / SHEET_ROWS);
                    sheet = FastExcel.writerSheet(index, title + (index + 1)).build();
                }
                writer.write(rows, sheet);
                if (rows.size() < BATCH_SIZE) {
                    return;
                }
                written += rows.size();
                cursor = rows.get(rows.size() - 1);
            }
        }
    }
}
