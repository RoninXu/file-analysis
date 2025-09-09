package com.ronin.mapper;

import com.ronin.model.TaskProgress;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface TaskProgressMapper {

    @Insert("INSERT INTO task_progress (task_id, file_upload_id, task_type, status, total_records, " +
            "processed_records, success_records, failed_records, error_message, started_time, " +
            "completed_time, created_time, updated_time) " +
            "VALUES (#{taskId}, #{fileUploadId}, #{taskType}, #{status}, #{totalRecords}, " +
            "#{processedRecords}, #{successRecords}, #{failedRecords}, #{errorMessage}, " +
            "#{startedTime}, #{completedTime}, NOW(), NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(TaskProgress taskProgress);

    @Update("UPDATE task_progress SET status = #{status}, processed_records = #{processedRecords}, " +
            "success_records = #{successRecords}, failed_records = #{failedRecords}, " +
            "error_message = #{errorMessage}, updated_time = NOW() " +
            "WHERE task_id = #{taskId}")
    int updateProgress(TaskProgress taskProgress);

    @Update("UPDATE task_progress SET status = #{status}, completed_time = NOW(), updated_time = NOW() " +
            "WHERE task_id = #{taskId}")
    int updateStatus(@Param("taskId") String taskId, @Param("status") TaskProgress.TaskStatus status);

    @Update("UPDATE task_progress SET total_records = #{totalRecords}, updated_time = NOW() " +
            "WHERE task_id = #{taskId}")
    int updateTotalRecords(@Param("taskId") String taskId, @Param("totalRecords") Integer totalRecords);

    @Select("SELECT * FROM task_progress WHERE task_id = #{taskId}")
    TaskProgress findByTaskId(@Param("taskId") String taskId);

    @Select("SELECT * FROM task_progress WHERE id = #{id}")
    TaskProgress findById(@Param("id") Long id);

    @Select("SELECT * FROM task_progress WHERE file_upload_id = #{fileUploadId} ORDER BY created_time DESC")
    List<TaskProgress> findByFileUploadId(@Param("fileUploadId") Long fileUploadId);

    @Select("SELECT * FROM task_progress WHERE status = #{status} ORDER BY created_time DESC LIMIT #{limit}")
    List<TaskProgress> findByStatus(@Param("status") TaskProgress.TaskStatus status, 
                                   @Param("limit") Integer limit);

    @Select("SELECT * FROM task_progress WHERE task_type = #{taskType} AND status = #{status} " +
            "ORDER BY created_time DESC LIMIT #{limit}")
    List<TaskProgress> findByTaskTypeAndStatus(@Param("taskType") TaskProgress.TaskType taskType,
                                             @Param("status") TaskProgress.TaskStatus status,
                                             @Param("limit") Integer limit);

    @Delete("DELETE FROM task_progress WHERE task_id = #{taskId}")
    int deleteByTaskId(@Param("taskId") String taskId);
}