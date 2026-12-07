package com.asp.search.config;

import com.asp.search.index.IndexAliasRegistry;
import com.asp.search.index.OutputIndex;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SearchConfig {

    @Bean
    public OutputIndex outputIndex() {
        return new OutputIndex();
    }

    @Bean
    public IndexAliasRegistry indexAliasRegistry() {
        return IndexAliasRegistry.defaults();
    }
}
