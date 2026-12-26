package com.example.reviewtracker.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import com.example.reviewtracker.domain.Document;

@Mapper
public interface DocumentMapper {

    @Select("SELECT id, name, edition FROM documents ORDER BY id")
    List<Document> findAll();
}
