package com.xakcch.project.oa;

/** OA 接口或同步过程异常。 */
public class OaException extends RuntimeException
{
    private static final long serialVersionUID = 1L;

    public OaException(String message)
    {
        super(message);
    }

    public OaException(String message, Throwable cause)
    {
        super(message, cause);
    }
}
