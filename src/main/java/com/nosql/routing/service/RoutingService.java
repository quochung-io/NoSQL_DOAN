package com.nosql.routing.service;

import com.nosql.routing.dao.RoutingDao;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class RoutingService {

    private final RoutingDao routingDao;

    public RoutingService(RoutingDao routingDao) {
        this.routingDao = routingDao;
    }

    public Map<String, List<Map<String, Object>>> getFullFallbackPlan(String lecturerUid) {
        List<Map<String, Object>> colleagues = routingDao.getColleagueSubstitutes(lecturerUid);
        List<Map<String, Object>> chain = routingDao.getEscalationChain(lecturerUid);

        List<Map<String, Object>> escalationTargets = chain.size() > 1
                ? chain.subList(1, chain.size())
                : Collections.emptyList();

        Map<String, List<Map<String, Object>>> plan = new HashMap<>();
        plan.put("colleagues", colleagues);
        plan.put("escalation_targets", escalationTargets);
        return plan;
    }
}
