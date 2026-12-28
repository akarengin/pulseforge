package com.akarengin.pulseforge.project.repository;

import com.akarengin.pulseforge.project.entity.Project;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ProjectRepository extends JpaRepository<Project, UUID> {
    
    List<Project> findByWorkspace_Id(UUID workspaceId);

    @Query("select p from Project p where p.workspace.id = :workspaceId and exists "
            + "(select pm.id from ProjectMembership pm where pm.project.id = p.id and pm.user.id = :userId)")
    List<Project> findAssignedToUser(@Param("workspaceId") UUID workspaceId,
                                     @Param("userId") UUID userId);
    
    // The method uses Spring Data JPA's query derivation to automatically generate the SQL query
    // The underscore notation (Workspace_Id) navigates the relationship to the workspace entity's id field
    Optional<Project> findByWorkspace_IdAndId(UUID workspaceId, UUID id);

    boolean existsByWorkspace_IdAndName(UUID workspaceId, String name);
}
