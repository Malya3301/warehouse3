package com.example.warehouse.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.ModelAndView;

@Controller
@RequestMapping("/error")
public class FriendlyErrorController {
    @org.springframework.web.bind.annotation.RequestMapping(value = {"", "/"}, method = {RequestMethod.GET, RequestMethod.POST})
    public ModelAndView servletError(HttpServletRequest request) {
        Object statusValue = request.getAttribute("jakarta.servlet.error.status_code");
        int code = statusValue instanceof Integer value ? value : 500;
        int safeCode = code == 403 || code == 404 ? code : 500;
        ModelAndView view = new ModelAndView("error/" + safeCode);
        view.setStatus(org.springframework.http.HttpStatus.valueOf(safeCode));
        view.addObject("receiveCsrfError", request.getAttribute("receiveCsrfError"));
        return view;
    }

    @org.springframework.web.bind.annotation.RequestMapping(value = "/{code}", method = {RequestMethod.GET, RequestMethod.POST})
    public ModelAndView friendlyError(@PathVariable int code, HttpServletRequest request) {
        int safeCode = code == 403 || code == 404 ? code : 500;
        ModelAndView view = new ModelAndView("error/" + safeCode);
        view.setStatus(org.springframework.http.HttpStatus.valueOf(safeCode));
        view.addObject("receiveCsrfError", request.getAttribute("receiveCsrfError"));
        return view;
    }
}
