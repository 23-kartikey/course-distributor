/* eslint-disable react-refresh/only-export-components */
import { createContext, useContext, useEffect, useState } from "react";

type AuthContextType = {
    isAuthenticated: boolean,
    login: (token: string, username: string) => void;
    logout: () => void;
};

const AuthContext = createContext<AuthContextType | null>(null);

export const AuthProvider = ({ children }:{ children: React.ReactNode }) => {

    const [isAuthenticated, setIsAuthenticated] = useState(() => !!localStorage.getItem("token"));

    useEffect(()=>{
        const expired = () => setIsAuthenticated(false);
        window.addEventListener("auth-expired", expired);
        return () => window.removeEventListener("auth-expired", expired);
    }, []);

    const login = (token : string, username: string) => {
        localStorage.setItem("token", token);
        localStorage.setItem("username", username);
        setIsAuthenticated(true);
    }

    const logout = () => {
        localStorage.removeItem("token");
        localStorage.removeItem("username");
        setIsAuthenticated(false);
    }

    return(
        <AuthContext.Provider value = {{isAuthenticated, login, logout}}>
        {children}
        </AuthContext.Provider>
    );

}

export const useAuth = () => {
    const context = useContext(AuthContext);

    if(!context){
        throw new Error("useAuth must be used inside AuthProvider");
    }

    return  context;
}

export default AuthContext;
