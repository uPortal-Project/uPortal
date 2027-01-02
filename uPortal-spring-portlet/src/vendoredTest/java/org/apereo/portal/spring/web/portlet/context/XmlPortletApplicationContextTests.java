/*
 * Copyright 2002-2015 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
// Changed by uPortal (see uPortal-spring-portlet/README.md)

package org.apereo.portal.spring.web.portlet.context;

import java.util.Locale;

import javax.portlet.PortletConfig;
import javax.portlet.PortletContext;

import org.junit.jupiter.api.Test;

import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.NoSuchMessageException;
import org.apereo.portal.spring.mock.web.portlet.MockPortletConfig;
import org.apereo.portal.spring.mock.web.portlet.MockPortletContext;
import org.apereo.portal.spring.tests.sample.beans.TestBean;

import static org.junit.jupiter.api.Assertions.*;

/**
 * @author Rod Johnson
 * @author Juergen Hoeller
 * @author Mark Fisher
 * @author Chris Beams
 */
public class XmlPortletApplicationContextTests extends AbstractXmlWebApplicationContextTests {

	private ConfigurablePortletApplicationContext root;

	@Override
	protected ConfigurableApplicationContext createContext() throws Exception {
		root = new XmlPortletApplicationContext();
		PortletContext portletContext = new MockPortletContext();
		PortletConfig portletConfig = new MockPortletConfig(portletContext);
		root.setPortletConfig(portletConfig);
		root.setConfigLocations(new String[] {"/org/apereo/portal/spring/web/portlet/context/WEB-INF/applicationContext.xml"});
		root.addBeanFactoryPostProcessor(new BeanFactoryPostProcessor() {
			@Override
			public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) throws BeansException {
				beanFactory.addBeanPostProcessor(new BeanPostProcessor() {
					@Override
					public Object postProcessBeforeInitialization(Object bean, String beanName) throws BeansException {
						if (bean instanceof TestBean) {
							((TestBean) bean).getFriends().add("myFriend");
						}
						return bean;
					}

					@Override
					public Object postProcessAfterInitialization(Object bean, String beanName) throws BeansException {
						return bean;
					}
				});
			}
		});
		root.refresh();
		XmlPortletApplicationContext pac = new XmlPortletApplicationContext();
		pac.setParent(root);
		pac.setPortletConfig(portletConfig);
		pac.setNamespace("test-portlet");
		pac.setConfigLocations(new String[] {"/org/apereo/portal/spring/web/portlet/context/WEB-INF/test-portlet.xml"});
		pac.refresh();
		return pac;
	}

	/**
	 * Overridden in order to use MockPortletConfig
	 * @see org.springframework.web.context.XmlWebApplicationContextTests#testWithoutMessageSource()
	 */
	@Test
	@SuppressWarnings("resource")
	public void withoutMessageSource() throws Exception {
		MockPortletContext portletContext = new MockPortletContext("");
		MockPortletConfig portletConfig = new MockPortletConfig(portletContext);
		XmlPortletApplicationContext pac = new XmlPortletApplicationContext();
		pac.setParent(root);
		pac.setPortletConfig(portletConfig);
		pac.setNamespace("testNamespace");
		pac.setConfigLocations(new String[] {"/org/apereo/portal/spring/web/portlet/context/WEB-INF/test-portlet.xml"});
		pac.refresh();
		try {
			pac.getMessage("someMessage", null, Locale.getDefault());
			fail("Should have thrown NoSuchMessageException");
		}
		catch (NoSuchMessageException ex) {
			// expected;
		}
		String msg = pac.getMessage("someMessage", null, "default", Locale.getDefault());
		assertEquals("default", msg, "Default message returned");
	}

	/**
	 * Overridden in order to access the root ApplicationContext.
	 *
	 * @see org.springframework.web.context.XmlWebApplicationContextTests#contextNesting()
	 */
	@Test
	@Override
	public void contextNesting() {
		TestBean father = (TestBean) this.applicationContext.getBean("father");
		assertTrue(father != null, "Bean from root context");
		assertTrue(father.getFriends().contains("myFriend"), "Custom BeanPostProcessor applied");

		TestBean rod = (TestBean) this.applicationContext.getBean("rod");
		assertTrue("Rod".equals(rod.getName()), "Bean from child context");
		assertTrue(rod.getSpouse() == father, "Bean has external reference");
		assertTrue(!rod.getFriends().contains("myFriend"), "Custom BeanPostProcessor not applied");

		rod = (TestBean) this.root.getBean("rod");
		assertTrue("Roderick".equals(rod.getName()), "Bean from root context");
		assertTrue(rod.getFriends().contains("myFriend"), "Custom BeanPostProcessor applied");
	}

	@Test
	@Override
	public void count() {
		assertTrue(this.applicationContext.getBeanDefinitionCount() == 15,
				"should have 15 beans, not "+ this.applicationContext.getBeanDefinitionCount());
	}

	@Test
	public void portletContextAwareBean() {
		PortletContextAwareBean bean = (PortletContextAwareBean)this.applicationContext.getBean("portletContextAwareBean");
		assertNotNull(bean.getPortletContext());
	}

	@Test
	public void portletConfigAwareBean() {
		PortletConfigAwareBean bean = (PortletConfigAwareBean)this.applicationContext.getBean("portletConfigAwareBean");
		assertNotNull(bean.getPortletConfig());
	}

}
