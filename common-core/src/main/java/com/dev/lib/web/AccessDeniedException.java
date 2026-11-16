package com.dev.lib.web;

import com.dev.lib.exceptions.BizException;
import com.dev.lib.web.model.StandardErrorCodes;

public class AccessDeniedException extends BizException {


	public AccessDeniedException(String message) {

		super(StandardErrorCodes.PERMISSION_DENIED, message);
	}

	public AccessDeniedException(Object... args) {

		super(StandardErrorCodes.PERMISSION_DENIED, "permission.access_denied");
		i18n(args);
	}

}
