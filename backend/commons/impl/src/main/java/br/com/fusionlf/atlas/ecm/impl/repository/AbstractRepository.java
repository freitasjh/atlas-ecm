package br.com.fusionlf.atlas.ecm.impl.repository;


import jakarta.persistence.EntityManager;
import jakarta.persistence.NoResultException;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import jakarta.persistence.Table;
import org.jspecify.annotations.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.NoRepositoryBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.ParameterizedType;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@NoRepositoryBean
public abstract class AbstractRepository<T, J> implements CrudRepository<T, J> {

    @SuppressWarnings("unchecked")
	private Class<T> entityClass = (Class<T>) ((ParameterizedType)getClass().getGenericSuperclass()).getActualTypeArguments()[0];


    @PersistenceContext
    protected EntityManager entityManager;

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    @NonNull
    public <S extends T> S save(@NonNull S entity) {
        return savePrivate(entity);
    }

    private <S extends T> S savePrivate(S entity) {
        entityManager.persist(entity);
        return entity;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public <S extends T> S update(S entity){
        return updatePrivate(entity);
    }

    private <S extends T> S updatePrivate(S entity){
        return entityManager.merge(entity);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    @NonNull
    public <S extends T> Iterable<S> saveAll(Iterable<S> entities) {
        List<S> result = new ArrayList<>();
        entities.forEach(entity -> result.add(savePrivate(entity)));
        return result;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public <S extends T> Iterable<S> updateAll(Iterable<S> entities) {
        List<S> result = new ArrayList<>();
        entities.forEach(entity -> result.add(updatePrivate(entity)));
        return result;
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS)
    public @NonNull Optional<T> findById(@NonNull J id) {
        return findByIdPrivate(id);
    }

    private Optional<T> findByIdPrivate(J id) {
        T entity = entityManager.find(entityClass, id);
        return Optional.ofNullable(entity);
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS)
    public boolean existsById(@NonNull J id) {
        return findByIdPrivate(id).isPresent();
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public @NonNull Iterable<T> findAll() {
        return findAllPrivate();
    }

    @Transactional(propagation = Propagation.SUPPORTS)
    public Page<T> findAll(Pageable pageable) {
        long total = count();
        String baseQuery = "SELECT o FROM " + entityClass.getSimpleName() + " o";
        String queryWithSort = baseQuery + buildOrderBy(pageable.getSort());
        var typedQuery = entityManager.createQuery(queryWithSort, entityClass)
                .setFirstResult((int) pageable.getOffset())
                .setMaxResults(pageable.getPageSize());
        var content = typedQuery.getResultList();
        return new PageImpl<>(content, pageable, total);
    }

    private String buildOrderBy(Sort sort) {
        if (sort == null || sort.isUnsorted()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(" ORDER BY ");
        boolean first = true;
        for (Sort.Order order : sort) {
            if (!first) {
                sb.append(", ");
            }
            sb.append("o.").append(order.getProperty()).append(" ").append(order.getDirection().name());
            first = false;
        }
        return sb.toString();
    }

    private Iterable<T> findAllPrivate() {
        return entityManager.createQuery("SELECT o FROM "+entityClass.getSimpleName()+" o", entityClass).getResultList();
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS)
    @NonNull
    public Iterable<T> findAllById(Iterable<J> ids) {
        List<T> result = new ArrayList<>();

        ids.forEach(id -> {
            Optional<T> obj = findByIdPrivate(id);
            obj.ifPresent(result::add);
        });

        return result;
    }

    @Transactional(propagation = Propagation.SUPPORTS)
    public T getOne(J id){
        return entityManager.getReference(entityClass, id);
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS)
    public long count() {
        return (long) (entityManager.createQuery("SELECT COUNT(o) FROM "+entityClass.getSimpleName()+" o")).getSingleResult();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void deleteById(@NonNull J id) {
        Optional<T> entity = findByIdPrivate(id);
        T entityToDelete = entity.orElseThrow(() -> new IllegalArgumentException("Entity not found"));

        entityManager.remove(entityToDelete);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void delete(@NonNull T entity) {
        entityManager.remove(entity);
    }

    @Override
    public void deleteAllById(Iterable<? extends J> iterable) {

    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void deleteAll(Iterable<? extends T> entities) {
        entities.forEach(this::delete);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void deleteAll() {
        Iterable<T> listAll = findAllPrivate();
        listAll.forEach(this::delete);
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void flush(){ entityManager.flush();}

    @Transactional(propagation = Propagation.REQUIRED)
    public <S extends T> S savedAndFlush(S entity){
        entityManager.persist(entity);
        entityManager.flush();
        return entity;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public <S extends T> S updateAndFlush(S entity){
        entityManager.merge(entity);
        entityManager.flush();
        return entity;
    }

    @Transactional(propagation = Propagation.SUPPORTS)
    public T findByIdOrNull(@NonNull J id){
        Optional<T> entity = findByIdPrivate(id);
        return entity.orElse(null);
    }

    @Transactional(propagation = Propagation.SUPPORTS)
    public Optional<T> findByIdIncludingDeleted(J id) {
        String tableName = getTableName();
        try {
            T entity = (T) entityManager.createNativeQuery(
                "SELECT * FROM " + tableName + " WHERE id = :id", entityClass)
                .setParameter("id", id)
                .getSingleResult();
            return Optional.ofNullable(entity);
        } catch (NoResultException e) {
            return Optional.empty();
        }
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void restore(J id) {
        String tableName = getTableName();
        entityManager.createNativeQuery(
            "UPDATE " + tableName + " SET deleted_at = NULL WHERE id = :id")
            .setParameter("id", id)
            .executeUpdate();
        entityManager.clear();
    }

    private String getTableName() {
        Table table = entityClass.getAnnotation(Table.class);
        if (table != null) {
            return table.name();
        }
        // Fallback: convert CamelCase to snake_case
        String simpleName = entityClass.getSimpleName();
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < simpleName.length(); i++) {
            char c = simpleName.charAt(i);
            if (Character.isUpperCase(c)) {
                if (i > 0) result.append('_');
                result.append(Character.toLowerCase(c));
            } else {
                result.append(c);
            }
        }
        return result.toString();
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void saveNativeQuery(String nativeQuery) {
        entityManager.createNativeQuery(nativeQuery).executeUpdate();
    }

    protected void setParametersOnQuery(Query query, Map<String, Object> setParams){
        if((setParams != null) && !setParams.isEmpty()){
            for (Map.Entry<String, Object> entry : setParams.entrySet()) {
                query.setParameter(entry.getKey(), entry.getValue());
            }
        }
    }
}
