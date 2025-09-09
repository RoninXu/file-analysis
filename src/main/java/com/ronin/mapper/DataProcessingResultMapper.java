package com.ronin.mapper;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ronin.service.DataProcessingService;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface DataProcessingResultMapper {

    @Insert("INSERT INTO data_processing_results (task_id, business_id, source_data, processed_data, " +
            "processing_status, error_message, processing_time) " +
            "VALUES (#{taskId}, #{businessId}, #{sourceData}, #{processedData}, " +
            "#{processingStatus}, #{errorMessage}, NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(DataProcessingResultEntity result);

    @Insert("<script>" +
            "INSERT INTO data_processing_results (task_id, business_id, source_data, processed_data, " +
            "processing_status, error_message, processing_time) VALUES " +
            "<foreach collection='results' item='result' separator=','>" +
            "(#{result.taskId}, #{result.businessId}, #{result.sourceData}, #{result.processedData}, " +
            "#{result.processingStatus}, #{result.errorMessage}, NOW())" +
            "</foreach>" +
            "</script>")
    int batchInsert(@Param("results") List<DataProcessingResultEntity> results);

    @Select("SELECT * FROM data_processing_results WHERE task_id = #{taskId} ORDER BY processing_time")
    List<DataProcessingResultEntity> findByTaskId(@Param("taskId") String taskId);

    @Select("SELECT * FROM data_processing_results WHERE business_id = #{businessId} ORDER BY processing_time DESC LIMIT 1")
    DataProcessingResultEntity findLatestByBusinessId(@Param("businessId") String businessId);

    @Select("SELECT * FROM data_processing_results WHERE processing_status = #{status} " +
            "ORDER BY processing_time DESC LIMIT #{limit}")
    List<DataProcessingResultEntity> findByStatus(@Param("status") String status, @Param("limit") Integer limit);

    @Select("SELECT COUNT(*) FROM data_processing_results WHERE task_id = #{taskId}")
    int countByTaskId(@Param("taskId") String taskId);

    @Select("SELECT COUNT(*) FROM data_processing_results WHERE task_id = #{taskId} AND processing_status = #{status}")
    int countByTaskIdAndStatus(@Param("taskId") String taskId, @Param("status") String status);

    @Update("UPDATE data_processing_results SET processing_status = #{status}, error_message = #{errorMessage} " +
            "WHERE business_id = #{businessId}")
    int updateStatusByBusinessId(@Param("businessId") String businessId, 
                                @Param("status") String status, 
                                @Param("errorMessage") String errorMessage);

    @Delete("DELETE FROM data_processing_results WHERE task_id = #{taskId}")
    int deleteByTaskId(@Param("taskId") String taskId);

    @Delete("DELETE FROM data_processing_results WHERE processing_time < #{beforeTime}")
    int deleteOldResults(@Param("beforeTime") java.time.LocalDateTime beforeTime);

    /**
     * 数据处理结果实体类
     */
    class DataProcessingResultEntity {
        private Long id;
        private String taskId;
        private String businessId;
        private String sourceData;      // JSON格式的原始数据
        private String processedData;   // JSON格式的处理后数据
        private String processingStatus;
        private String errorMessage;
        private java.time.LocalDateTime processingTime;

        // 静态工厂方法
        public static DataProcessingResultEntity fromProcessingResult(DataProcessingService.ProcessingResult result) {
            DataProcessingResultEntity entity = new DataProcessingResultEntity();
            
            if (result.getRecord() != null) {
                entity.setTaskId("unknown"); // 需要从外部传入
                entity.setBusinessId(result.getRecord().getBusinessId());
                
                try {
                    // 序列化原始数据
                    ObjectMapper mapper = new ObjectMapper();
                    entity.setSourceData(mapper.writeValueAsString(result.getRecord()));
                    
                    // 序列化处理后数据
                    if (result.getRecord().getCalculatedValue() != null) {
                        entity.setProcessedData(mapper.writeValueAsString(result.getRecord().getCalculatedValue()));
                    }
                    
                } catch (Exception e) {
                    entity.setSourceData(result.getRecord().toString());
                    entity.setProcessedData(String.valueOf(result.getRecord().getCalculatedValue()));
                }
            }
            
            entity.setProcessingStatus(result.isSuccess() ? "SUCCESS" : "FAILED");
            entity.setErrorMessage(result.getErrorMessage());
            
            return entity;
        }

        // Getters and Setters
        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }

        public String getTaskId() { return taskId; }
        public void setTaskId(String taskId) { this.taskId = taskId; }

        public String getBusinessId() { return businessId; }
        public void setBusinessId(String businessId) { this.businessId = businessId; }

        public String getSourceData() { return sourceData; }
        public void setSourceData(String sourceData) { this.sourceData = sourceData; }

        public String getProcessedData() { return processedData; }
        public void setProcessedData(String processedData) { this.processedData = processedData; }

        public String getProcessingStatus() { return processingStatus; }
        public void setProcessingStatus(String processingStatus) { this.processingStatus = processingStatus; }

        public String getErrorMessage() { return errorMessage; }
        public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }

        public java.time.LocalDateTime getProcessingTime() { return processingTime; }
        public void setProcessingTime(java.time.LocalDateTime processingTime) { this.processingTime = processingTime; }
    }
}