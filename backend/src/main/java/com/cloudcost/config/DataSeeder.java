package com.cloudcost.config;

import com.cloudcost.model.*;
import com.cloudcost.repository.*;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.*;
import java.math.BigDecimal;
import java.time.LocalDate;

@Configuration
public class DataSeeder {
    @Bean
    CommandLineRunner seed(BillingRecordRepository records, BudgetRepository budgets) {
        return args -> {
            if(records.count()==0) {
                String[][] rows = {
                    {"2026-09-03","AWS","Amazon EC2","ap-south-1","100","120.00"},
                    {"2026-09-12","AWS","Amazon S3","ap-south-1","800","28.00"},
                    {"2026-09-18","AWS","Amazon RDS","ap-south-1","30","65.00"},
                    {"2026-10-04","AWS","Amazon EC2","ap-south-1","130","145.00"},
                    {"2026-10-13","AWS","Amazon S3","ap-south-1","950","32.00"},
                    {"2026-10-21","AWS","Amazon RDS","ap-south-1","30","70.00"},
                    {"2026-11-02","AWS","Amazon EC2","ap-south-1","180","220.00"},
                    {"2026-11-10","AWS","Amazon S3","ap-south-1","1200","45.00"},
                    {"2026-11-19","AWS","Amazon RDS","ap-south-1","40","95.00"},
                    {"2026-12-02","AWS","Amazon EC2","ap-south-1","210","280.00"},
                    {"2026-12-02","AWS","Amazon S3","ap-south-1","1300","52.00"},
                    {"2026-12-03","AWS","Amazon RDS","ap-south-1","42","110.00"}
                };
                for(String[] r:rows) records.save(new BillingRecord(LocalDate.parse(r[0]),r[1],r[2],r[3],
                    new BigDecimal(r[4]),new BigDecimal(r[5]),"USD"));
            }
            if(budgets.count()==0) budgets.save(new Budget("Monthly cloud budget",new BigDecimal("500.00"),"USD"));
        };
    }
}
