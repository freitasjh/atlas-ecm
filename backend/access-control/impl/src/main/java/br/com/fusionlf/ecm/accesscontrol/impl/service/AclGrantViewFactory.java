package br.com.fusionlf.ecm.accesscontrol.impl.service;

import br.com.fusionlf.ecm.accesscontrol.api.domain.GrantView;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeGrant;
import br.com.fusionlf.ecm.accesscontrol.api.domain.SubjectType;
import br.com.fusionlf.ecm.accesscontrol.impl.entity.NodeGrantEntity;
import br.com.fusionlf.ecm.accesscontrol.impl.mapper.NodeGrantDomainMapper;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.identity.api.service.CompanyUserService;
import br.com.fusionlf.ecm.organization.api.domain.Group;
import br.com.fusionlf.ecm.organization.api.service.GroupService;
import org.springframework.stereotype.Component;

import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Projects {@code node_grant} rows into {@link GrantView}, including the optional subject label.
 * Shared by the permission application service and the read paths of {@code NodeGrantServiceImpl}
 * so both return the same projection. Labels are best effort: an unresolvable subject yields
 * {@code null} instead of failing the request, and no label is ever persisted in the audit trail.
 */
@Component
public class AclGrantViewFactory {

    private static final String EVERYONE_LABEL = "Todos";

    private final NodeGrantDomainMapper mapper = NodeGrantDomainMapper.of();
    private final CompanyUserService companyUserService;
    private final GroupService groupService;

    public AclGrantViewFactory(CompanyUserService companyUserService, GroupService groupService) {
        this.companyUserService = Objects.requireNonNull(companyUserService, "companyUserService must not be null");
        this.groupService = Objects.requireNonNull(groupService, "groupService must not be null");
    }

    public List<GrantView> toViews(List<NodeGrantEntity> entities) {
        if (entities == null || entities.isEmpty()) {
            return List.of();
        }
        List<GrantView> views = new ArrayList<>(entities.size());
        for (NodeGrantEntity entity : entities) {
            NodeGrant domain = mapper.toDomain(entity);
            views.add(new GrantView(domain.getId(), subjectTypeOf(domain), domain.getSubjectUserId(),
                    domain.getSubjectGroupId(), subjectLabelOf(domain), domain.getLevel(),
                    domain.getGrantedBy(), domain.getCreatedAt() == null ? null
                            : domain.getCreatedAt().atZone(ZoneOffset.UTC).toInstant()));
        }
        return views;
    }

    private SubjectType subjectTypeOf(NodeGrant domain) {
        if (domain.isSubjectEveryone()) {
            return SubjectType.EVERYONE;
        }
        return domain.getSubjectGroupId() != null ? SubjectType.GROUP : SubjectType.USER;
    }

    private String subjectLabelOf(NodeGrant domain) {
        try {
            if (domain.isSubjectEveryone()) {
                return EVERYONE_LABEL;
            }
            if (domain.getSubjectGroupId() != null) {
                Group group = groupService.findById(domain.getSubjectGroupId());
                return group == null ? null : group.getName();
            }
            if (domain.getSubjectUserId() != null) {
                CompanyUser member = companyUserService.findById(domain.getSubjectUserId());
                if (member == null || member.getUserId() == null) {
                    return null;
                }
                User user = companyUserService.resolveUser(member.getUserId());
                return user == null ? null : user.getName();
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }
}
