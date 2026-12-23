// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.context.support.GenericApplicationContext;

import cn.dinodev.spring.auth.Permission;
import cn.dinodev.spring.auth.annotation.CheckResource;
import cn.dinodev.spring.auth.aop.AuthzMethodInterceptor;
import cn.dinodev.spring.auth.exception.AuthorizationException;
import cn.dinodev.spring.auth.session.AuthSession;
import cn.dinodev.spring.auth.support.WildcardPermission;
import cn.dinodev.spring.commons.context.ContextHelper;
import cn.dinodev.spring.core.it.TenantEntities.RoleEntity;
import cn.dinodev.spring.core.modules.iam.RoleEntityBase;
import cn.dinodev.spring.core.service.CustomQuery;
import cn.dinodev.spring.core.service.Service;
import cn.dinodev.spring.core.vo.VoImplBase;
import cn.dinodev.spring.data.domain.EntityBase;
import cn.dinodev.spring.data.domain.LogicalDelete;

@DisplayName("CrudControllerBase.status：设置为 deleted 等同于删除")
@SuppressWarnings("unchecked")
class CrudStatusPermissionTest {

  static class Plain extends EntityBase<Long> {
  }

  static class Soft extends EntityBase<Long> implements LogicalDelete {
  }

  static class Vo extends VoImplBase<Long> {
  }

  @CheckResource(name = "sys.item")
  static class ItemController<E extends EntityBase<Long>>
      implements CrudControllerBase<Service<E, Long>, E, Vo, CustomQuery, Object, Long> {

    private final Service<E, Long> service;
    private final Class<E> type;

    ItemController(final Service<E, Long> service, final Class<E> type) {
      this.service = service;
      this.type = type;
    }

    @Override
    public Service<E, Long> service() {
      return service;
    }

    @Override
    public Class<E> entityClass() {
      return type;
    }
  }

  private final ApplicationContext previous = ContextHelper.getApplicationContext();
  private final Service<Soft, Long> softService = mock(Service.class);
  private final Service<Plain, Long> plainService = mock(Service.class);

  @AfterEach
  void restore() {
    ContextHelper.setApplicationContext(previous);
  }

  private <E extends EntityBase<Long>> ItemController<E> controller(final Service<E, Long> service,
      final Class<E> type, final String... permissions) {
    final AuthSession session = mock(AuthSession.class);
    when(session.getSubjectType()).thenReturn("staff");
    when(session.getSubjectPermissions())
        .thenReturn(List.of(permissions).stream().<Permission>map(WildcardPermission::of).toList());
    final GenericApplicationContext context = new GenericApplicationContext();
    final ProxyFactory factory = new ProxyFactory(new ItemController<>(service, type));
    factory.setProxyTargetClass(true);
    factory.addAdvice(new AuthzMethodInterceptor(() -> session, context.getBeanFactory()));
    final var proxy = (ItemController<E>) factory.getProxy();
    context.registerBean(ItemController.class, () -> proxy);
    context.refresh();
    ContextHelper.setApplicationContext(context);
    return proxy;
  }

  @Test
  @DisplayName("逻辑删除的实体：只有执行权限时拒绝，有删除权限时按删除处理")
  void softDeleteRequiresDeletePermission() {
    final var executeOnly = controller(softService, Soft.class, "sys.item:execute");
    assertThrows(AuthorizationException.class, () -> executeOnly.status(List.of(1L), "deleted"));
    verifyNoInteractions(softService);
    executeOnly.status(List.of(1L), "locked");
    verify(softService).updateStatusByIds(List.of(1L), "locked");

    controller(softService, Soft.class, "sys.item:execute", "sys.item:delete").status(List.of(1L), "deleted");
    verify(softService).removeByIds(List.of(1L));
  }

  @Test
  @DisplayName("非逻辑删除的实体：仍只更新状态，不会物理删除")
  void plainEntityOnlyUpdatesStatus() {
    controller(plainService, Plain.class, "sys.item:execute").status(List.of(1L), "deleted");
    verify(plainService).updateStatusByIds(List.of(1L), "deleted");
    verify(plainService, never()).removeByIds(any());
  }

  /** 框架自带的服务以实体基类声明，控制器只能写基类。 */
  static class RoleItemController
      implements CrudControllerBase<Service<RoleEntityBase, Long>, RoleEntityBase, Vo, CustomQuery, Object, Long> {

    private final Service<RoleEntityBase, Long> service = mock(Service.class);

    @Override
    public Service<RoleEntityBase, Long> service() {
      return service;
    }
  }

  @Test
  @DisplayName("控制器以实体基类声明时使用应用定义的实体")
  void entityClassOfFrameworkService() {
    final var controller = new RoleItemController();
    when(controller.service().getEntityClass()).thenAnswer(call -> RoleEntity.class);
    assertEquals(RoleEntity.class, controller.entityClass());
  }
}
