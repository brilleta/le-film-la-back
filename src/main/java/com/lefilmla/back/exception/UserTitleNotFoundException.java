package com.lefilmla.back.exception;

public class UserTitleNotFoundException extends RuntimeException {

	public UserTitleNotFoundException() {
		super("Ce titre n'est pas dans votre liste");
	}
}
