package com.ronin.mapper;

import com.ronin.model.FileUploadRecord;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface FileUploadMapper {

    @Insert("INSERT INTO file_upload_records (upload_id, file_name, file_size, s3_key, status, total_chunks, completed_chunks, created_time, updated_time) " +
            "VALUES (#{uploadId}, #{fileName}, #{fileSize}, #{s3Key}, #{status}, #{totalChunks}, #{completedChunks}, NOW(), NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(FileUploadRecord record);

    @Update("UPDATE file_upload_records SET status = #{status}, completed_chunks = #{completedChunks}, updated_time = NOW() " +
            "WHERE upload_id = #{uploadId}")
    int updateProgress(@Param("uploadId") String uploadId, 
                      @Param("status") FileUploadRecord.UploadStatus status,
                      @Param("completedChunks") Integer completedChunks);

    @Update("UPDATE file_upload_records SET s3_key = #{s3Key}, status = #{status}, updated_time = NOW() " +
            "WHERE upload_id = #{uploadId}")
    int updateS3Key(@Param("uploadId") String uploadId, 
                   @Param("s3Key") String s3Key,
                   @Param("status") FileUploadRecord.UploadStatus status);

    @Select("SELECT * FROM file_upload_records WHERE upload_id = #{uploadId}")
    FileUploadRecord findByUploadId(@Param("uploadId") String uploadId);

    @Select("SELECT * FROM file_upload_records WHERE id = #{id}")
    FileUploadRecord findById(@Param("id") Long id);

    @Select("SELECT * FROM file_upload_records WHERE status = #{status} ORDER BY created_time DESC LIMIT #{limit}")
    List<FileUploadRecord> findByStatus(@Param("status") FileUploadRecord.UploadStatus status, 
                                       @Param("limit") Integer limit);

    @Delete("DELETE FROM file_upload_records WHERE upload_id = #{uploadId}")
    int deleteByUploadId(@Param("uploadId") String uploadId);
}