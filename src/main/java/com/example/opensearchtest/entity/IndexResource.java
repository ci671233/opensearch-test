package com.example.opensearchtest.entity;

import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

import javax.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "tb_mt_resource")
@Data
@NoArgsConstructor
@AllArgsConstructor
@SqlResultSetMapping(
    name = "IndexResourceMapping",
    classes = @ConstructorResult(
        targetClass = IndexResource.class,
        columns = {
            @ColumnResult(name = "id", type = String.class),
            @ColumnResult(name = "title", type = String.class),
            @ColumnResult(name = "description", type = String.class),
            @ColumnResult(name = "publisher_name", type = String.class),
            @ColumnResult(name = "category_name", type = String.class),
            @ColumnResult(name = "type", type = String.class),
            @ColumnResult(name = "keyword", type = String.class),
            @ColumnResult(name = "issued", type = LocalDateTime.class),
            @ColumnResult(name = "modified", type = LocalDateTime.class),
            @ColumnResult(name = "data_format", type = String.class),
            @ColumnResult(name = "period_unit", type = String.class),
            @ColumnResult(name = "period_value", type = Integer.class),
            @ColumnResult(name = "download_count", type = Long.class),
            @ColumnResult(name = "like_count", type = Long.class),
            @ColumnResult(name = "total_file_size", type = Long.class),
            @ColumnResult(name = "view_count", type = Integer.class)
        }
    )
)
public class IndexResource {

    @Id
    @Column(name = "id")
    private String id;

    @Column(name = "title")
    private String title;

    @Column(name = "description")
    private String description;

    @Column(name = "publisher_name")
    private String publisherName;

    @Column(name = "category_name")
    private String categoryName;

    @Column(name = "type")
    private String type;

    @Column(name = "keyword")
    private String keyword;

    @Column(name = "issued")
    private LocalDateTime issued;

    @Column(name = "modified")
    private LocalDateTime modified;

    @Column(name = "data_format")
    private String dataFormat;

    @Column(name = "period_unit")
    private String periodUnit;

    @Column(name = "period_value")
    private Integer periodValue;

    @Column(name = "download_count")
    private Long downloadCount;

    @Column(name = "like_count")
    private Long likeCount;

    @Column(name = "total_file_size")
    private Long totalFileSize;

    @Column(name = "view_count")
    private Integer viewCount;


} 