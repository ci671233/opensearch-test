package com.example.opensearchtest.entity;

import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

import javax.persistence.*;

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
            @ColumnResult(name = "resource_seq", type = Long.class),
            @ColumnResult(name = "title", type = String.class),
            @ColumnResult(name = "description", type = String.class),
            @ColumnResult(name = "keyword", type = String.class),
            @ColumnResult(name = "landing_page", type = String.class),
            @ColumnResult(name = "concept_seq", type = String.class),
            @ColumnResult(name = "concept_name", type = String.class)
        }
    )
)
public class IndexResource {

    @Id
    @Column(name = "resource_seq")
    private Long resourceSeq;

    @Column(name = "title")
    private String title;

    @Column(name = "description")
    private String description;

    @Column(name = "keyword")
    private String keyword;

    @Column(name = "landing_page")
    private String landingPage;

    @Column(name = "concept_seq")
    private String conceptSeq;

    @Column(name = "concept_name")
    private String conceptName;
} 