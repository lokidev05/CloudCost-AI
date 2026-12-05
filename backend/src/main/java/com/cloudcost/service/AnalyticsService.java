package com.cloudcost.service;

import com.cloudcost.model.*;
import com.cloudcost.repository.*;
import org.springframework.stereotype.Service;
import java.math.*;
import java.time.*;
import java.time.temporal.*;
import java.util.*;
import java.util.stream.*;

@Service
public class AnalyticsService {
    private final BillingRecordRepository billing;
    private final BudgetRepository budgets;
    public AnalyticsService(BillingRecordRepository billing, BudgetRepository budgets) {
        this.billing=billing; this.budgets=budgets;
    }
    private List<BillingRecord> all(){ return billing.findAll(); }
    private BigDecimal sum(List<BillingRecord> rows){ return rows.stream().map(BillingRecord::getCost).reduce(BigDecimal.ZERO, BigDecimal::add); }
    private YearMonth currentMonth(){ return YearMonth.now(); }
    private List<BillingRecord> month(YearMonth m){ return all().stream().filter(r -> YearMonth.from(r.getDate()).equals(m)).toList(); }

    public Map<String,Object> overview() {
        YearMonth now=currentMonth(), prev=now.minusMonths(1);
        BigDecimal current=sum(month(now)), previous=sum(month(prev));
        BigDecimal change=previous.signum()==0 ? BigDecimal.ZERO :
            current.subtract(previous).multiply(BigDecimal.valueOf(100)).divide(previous,2,RoundingMode.HALF_UP);
        return Map.of("currentMonthSpend",current,"previousMonthSpend",previous,
            "percentageChange",change,"recordCount",billing.count(),"currency", "USD");
    }
    public List<Map<String,Object>> monthly() {
        Map<YearMonth,BigDecimal> grouped=all().stream().collect(Collectors.groupingBy(
            r -> YearMonth.from(r.getDate()), TreeMap::new, Collectors.reducing(BigDecimal.ZERO, BillingRecord::getCost, BigDecimal::add)));
        return grouped.entrySet().stream().map(e -> Map.<String,Object>of("month",e.getKey().toString(),"cost",e.getValue())).toList();
    }
    public List<Map<String,Object>> services() {
        Map<String,BigDecimal> grouped=all().stream().collect(Collectors.groupingBy(
            BillingRecord::getService, TreeMap::new, Collectors.reducing(BigDecimal.ZERO, BillingRecord::getCost, BigDecimal::add)));
        return grouped.entrySet().stream().sorted(Map.Entry.<String,BigDecimal>comparingByValue().reversed())
            .map(e -> Map.<String,Object>of("service",e.getKey(),"cost",e.getValue())).toList();
    }
    public List<Map<String,Object>> anomalies() {
        List<BillingRecord> rows=all();
        YearMonth latest=rows.stream().map(r -> YearMonth.from(r.getDate())).max(Comparator.naturalOrder()).orElse(currentMonth());
        Map<String,BigDecimal> current=rows.stream().filter(r -> YearMonth.from(r.getDate()).equals(latest))
            .collect(Collectors.groupingBy(BillingRecord::getService, Collectors.reducing(BigDecimal.ZERO,BillingRecord::getCost,BigDecimal::add)));
        Map<String,BigDecimal> previous=rows.stream().filter(r -> YearMonth.from(r.getDate()).equals(latest.minusMonths(1)))
            .collect(Collectors.groupingBy(BillingRecord::getService, Collectors.reducing(BigDecimal.ZERO,BillingRecord::getCost,BigDecimal::add)));
        List<Map<String,Object>> result=new ArrayList<>();
        current.forEach((service,cost)->{
            BigDecimal old=previous.getOrDefault(service,BigDecimal.ZERO);
            if(old.signum()>0 && cost.compareTo(old.multiply(new BigDecimal("1.5")))>0) {
                BigDecimal pct=cost.subtract(old).multiply(BigDecimal.valueOf(100)).divide(old,2,RoundingMode.HALF_UP);
                result.add(Map.of("service",service,"currentSpend",cost,"previousSpend",old,"increasePercent",pct,
                    "severity",pct.compareTo(new BigDecimal("100"))>=0?"HIGH":"MEDIUM"));
            }
        });
        return result;
    }
    public Map<String,Object> forecast() {
        List<Map<String,Object>> data=monthly();
        if(data.isEmpty()) return Map.of("nextMonth","N/A","predictedSpend",BigDecimal.ZERO,"method","Insufficient data");
        List<BigDecimal> vals=data.stream().map(d -> (BigDecimal)d.get("cost")).toList();
        BigDecimal prediction;
        if(vals.size()<2) prediction=vals.get(vals.size()-1);
        else {
            BigDecimal first=vals.get(0), last=vals.get(vals.size()-1);
            BigDecimal avgChange=last.subtract(first).divide(BigDecimal.valueOf(vals.size()-1),2,RoundingMode.HALF_UP);
            prediction=last.add(avgChange).max(BigDecimal.ZERO);
        }
        YearMonth lastMonth=YearMonth.parse((String)data.get(data.size()-1).get("month"));
        return Map.of("nextMonth",lastMonth.plusMonths(1).toString(),"predictedSpend",prediction,"method","Linear average change estimate");
    }
    public List<Map<String,Object>> insights() {
        List<Map<String,Object>> result=new ArrayList<>();
        List<Map<String,Object>> services=services();
        if(!services.isEmpty()) {
            Map<String,Object> top=services.get(0);
            result.add(Map.of("title","Largest cost area","message",top.get("service")+" is your highest cumulative spend category at "+top.get("cost")+".","type","INFO"));
        }
        List<Map<String,Object>> anomalies=anomalies();
        for(Map<String,Object> a:anomalies) result.add(Map.of("title","Unusual spending detected",
            "message",a.get("service")+" increased by "+a.get("increasePercent")+"% compared with the previous month. Review usage and resource sizing.","type","WARNING"));
        List<Budget> bs=budgets.findAll();
        BigDecimal spend=sum(month(currentMonth()));
        for(Budget b:bs) {
            if(spend.compareTo(b.getMonthlyLimit())>0) result.add(Map.of("title","Budget exceeded",
                "message",b.getName()+" is over its monthly limit. Current spend: "+spend+" "+b.getCurrency()+".","type","WARNING"));
            else if(spend.compareTo(b.getMonthlyLimit().multiply(new BigDecimal("0.8")))>0)
                result.add(Map.of("title","Budget nearing limit","message",b.getName()+" has used more than 80% of its monthly limit.","type","CAUTION"));
        }
        if(result.isEmpty()) result.add(Map.of("title","No major issues detected","message","Import billing data to generate more detailed cost insights.","type","INFO"));
        return result;
    }
}
