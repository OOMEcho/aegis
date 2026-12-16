package com.aegis.modules.log.service.impl;

import cn.idev.excel.ExcelWriter;
import cn.idev.excel.FastExcel;
import cn.idev.excel.write.metadata.WriteSheet;
import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import java.util.function.BiFunction;

final class LogExporter {
    private static final int BATCH_SIZE = 1000;
    private static final int SHEET_ROWS = 1000000;

    private LogExporter() {}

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
