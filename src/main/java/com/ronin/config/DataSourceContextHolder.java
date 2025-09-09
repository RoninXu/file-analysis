package com.ronin.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class DataSourceContextHolder {
    
    private static final Logger log = LoggerFactory.getLogger(DataSourceContextHolder.class);
    
    private static final ThreadLocal<DataSourceType> contextHolder = new ThreadLocal<>();
    
    public static void setDataSourceType(DataSourceType dataSourceType) {
        if (dataSourceType == null) {
            log.warn("数据源类型为null，使用默认主数据源");
            contextHolder.set(DataSourceType.MASTER);
        } else {
            contextHolder.set(dataSourceType);
        }
        log.debug("切换到数据源: {}", dataSourceType);
    }
    
    public static DataSourceType getDataSourceType() {
        DataSourceType dataSourceType = contextHolder.get();
        return dataSourceType != null ? dataSourceType : DataSourceType.MASTER;
    }
    
    public static void clearDataSourceType() {
        contextHolder.remove();
        log.debug("清除数据源上下文");
    }
    
    public static void useMaster() {
        setDataSourceType(DataSourceType.MASTER);
    }
    
    public static void useSlave() {
        setDataSourceType(DataSourceType.SLAVE);
    }
}