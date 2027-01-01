/**
 * Licensed to Apereo under one or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information regarding copyright ownership. Apereo
 * licenses this file to you under the Apache License, Version 2.0 (the "License"); you may not use
 * this file except in compliance with the License. You may obtain a copy of the License at the
 * following location:
 *
 * <p>http://www.apache.org/licenses/LICENSE-2.0
 *
 * <p>Unless required by applicable law or agreed to in writing, software distributed under the
 * License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
 * express or implied. See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apereo.portal.web.view;

import java.util.Locale;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.core.Ordered;
import org.springframework.core.io.Resource;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.springframework.web.context.support.WebApplicationObjectSupport;
import org.springframework.web.servlet.View;
import org.springframework.web.servlet.ViewResolver;
import org.springframework.web.servlet.view.BeanNameViewResolver;

/**
 * Finds a view by its name among the beans of an XML file, as the {@code XmlViewResolver} did that
 * Spring 7 removes. The beans have a context of their own, below the one of this resolver.
 *
 * <p>A name of a bean that isn't a view leads to the next resolver. {@code XmlViewResolver} threw
 * an exception.
 */
public class XmlFileViewResolver extends WebApplicationObjectSupport
        implements ViewResolver, Ordered, InitializingBean, DisposableBean {

    private final Resource location;
    private final BeanNameViewResolver views = new BeanNameViewResolver();
    private GenericWebApplicationContext context;
    private int order = Ordered.LOWEST_PRECEDENCE;

    public XmlFileViewResolver(Resource location) {
        this.location = location;
    }

    @Override
    public void afterPropertiesSet() {
        context = new GenericWebApplicationContext();
        context.setParent(getApplicationContext());
        context.setServletContext(getServletContext());
        new XmlBeanDefinitionReader(context).loadBeanDefinitions(location);
        context.refresh();
        views.setApplicationContext(context);
    }

    @Override
    public View resolveViewName(String viewName, Locale locale) {
        return views.resolveViewName(viewName, locale);
    }

    @Override
    public int getOrder() {
        return order;
    }

    public void setOrder(int order) {
        this.order = order;
    }

    @Override
    public void destroy() {
        context.close();
    }
}
